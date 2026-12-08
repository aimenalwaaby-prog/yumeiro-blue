/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.meta

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.meta.MediaDetails.Kind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * r41 item 63: one place that finds a title's full details. AniList first (anime, manga, novels), then MangaDex
 * and MangaBaka for manga and novels when AniList is missing or partial, and TMDB (through Yumeiro Cloud, so the
 * key stays on the server) for films and series. Every answer is kept in the app's files (not the cache folder),
 * so a title page opens at once on a revisit and is complete offline; a stale copy is shown and refreshed.
 */
object MediaDetailService {
    private const val TAG = "YuMediaDetail"
    /** A saved answer is refreshed after a week (scores and rankings move slowly). */
    private const val FRESH_MS = 7L * 86_400_000L
    /** "Nothing matched" is remembered for a day. */
    private const val NONE_MS = 86_400_000L

    /** What a page knows about its title. */
    data class Request(
        val kind: Kind, val title: String, val year: Int? = null, val altTitles: List<String> = emptyList(),
        val aniListId: Int? = null, val malId: Int? = null, val tmdbId: Int? = null, val imdbId: String? = null,
    ) {
        /** The saved-answer key: the strongest id we have, else kind + clean title + year. */
        val key: String get() = when {
            aniListId != null -> "al:$aniListId"
            malId != null && kind == Kind.ANIME -> "mal:$malId"
            tmdbId != null -> "tm:${kind.name}:$tmdbId"
            imdbId != null -> "imdb:$imdbId"
            else -> "q:${kind.name}:${norm(title)}:${year ?: ""}"
        }
    }

    private val ART_KINDS = setOf(Kind.ANIME, Kind.MOVIE, Kind.SERIES)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }
    private val memory = ConcurrentHashMap<String, MediaDetails>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    // region network seams (tests replace them)

    /** AniList GraphQL: (query, variables) → `data`, or throws. */
    @Volatile internal var aniList: suspend (String, JSONObject) -> JSONObject? = { q, v ->
        withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.anime.AniList.graphqlOrThrow(dev.asfakul.yumeiro.network.NetworkClient.get(), q, v, null) }
    }

    /** A plain GET returning the body, or null on HTTP errors; throws when offline. */
    @Volatile internal var httpGet: suspend (String) -> String? = { url ->
        withContext(Dispatchers.IO) {
            dev.asfakul.yumeiro.network.NetworkClient.get().newCall(
                okhttp3.Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "Yumeiro/${BuildConfig.VERSION_NAME} (https://yumeiro.click)").build(),
            ).execute().use { r -> if (r.isSuccessful) r.body.string() else null }
        }
    }

    /** Yumeiro Cloud hub GET of a path such as `/title?type=tv&id=1`, or null. */
    @Volatile internal var hubGet: suspend (String) -> String? = { path -> dev.asfakul.yumeiro.intel.MetaCache.hubGet(path) }

    // endregion

    // region AniList pacing: spaced calls, a minute's pause after HTTP 429

    private val aniGate = Mutex()
    @Volatile private var lastAniAt = 0L
    @Volatile private var pausedUntil = 0L
    @Volatile internal var spacingMs = 900L

    private suspend fun ani(q: String, v: JSONObject): JSONObject? = aniGate.withLock {
        val now = System.currentTimeMillis()
        if (now < pausedUntil) throw java.io.IOException("AniList paused (rate limit)")
        val wait = lastAniAt + spacingMs - now
        if (wait > 0) delay(wait)
        lastAniAt = System.currentTimeMillis()
        try { aniList(q, v) } catch (e: dev.asfakul.yumeiro.online.anime.AnimeIds.HttpError) {
            if (e.code == 429) pausedUntil = System.currentTimeMillis() + 60_000
            throw e
        }
    }

    // endregion

    /** The saved answer for [r] without any network, or null (for the first frame of a page). */
    suspend fun peek(c: Context, r: Request): MediaDetails? {
        memory[r.key]?.let { return it }
        return withContext(Dispatchers.IO) { read(c, r.key)?.second }?.also { memory[r.key] = it }
    }

    /**
     * Full details for [r]: the saved copy when it is fresh, else the services, else the stale copy (offline).
     * Null when nothing is known and nothing matched.
     */
    suspend fun load(c: Context, r: Request): MediaDetails? = locks.getOrPut(r.key) { Mutex() }.withLock {
        val saved = withContext(Dispatchers.IO) { read(c, r.key) }
        val now = System.currentTimeMillis()
        if (saved != null) {
            val (at, d) = saved
            if (d == null && now - at < NONE_MS) return@withLock null
            // r42: an answer saved before posters / backdrops were kept is fetched again once, for the Telegram banner.
            val artless = d != null && d.artV < 1 && r.kind in ART_KINDS
            if (d != null && !artless && now - at < FRESH_MS) return@withLock d.also { memory[r.key] = it }
        }
        val fresh = try { fetch(r) } catch (e: Exception) {
            Log.i(TAG, "fetch failed for ${r.kind}: ${e.javaClass.simpleName}")
            return@withLock saved?.second?.also { memory[r.key] = it }
        }
        withContext(Dispatchers.IO) { write(c, r.key, fresh, now) }
        if (fresh != null) memory[r.key] = fresh
        fresh ?: saved?.second
    }

    internal suspend fun fetch(r: Request): MediaDetails? = when (r.kind) {
        Kind.ANIME -> aniListFor(r)
        Kind.MANGA, Kind.NOVEL -> coroutineScope {
            val primary = runCatching { aniListFor(r) }.getOrNull()
            val needMore = primary == null || primary.titles.synonyms.isEmpty() || primary.tags.size < 5 || primary.relations.isEmpty() || primary.staff.isEmpty()
            if (!needMore) return@coroutineScope primary
            val dex = if (r.kind == Kind.MANGA) async { runCatching { mangaDex(r) }.getOrNull() } else null
            val baka = async { runCatching { mangaBaka(r) }.getOrNull() }
            var out = primary
            for (extra in listOfNotNull(dex?.await(), baka.await())) out = out?.let { MediaDetails.merge(it, extra) } ?: extra
            // MangaBaka knows the AniList id: one more try when the title search missed.
            val bakaId = out?.aniListId
            if (primary == null && bakaId != null) {
                val again = runCatching { aniListById(bakaId) }.getOrNull()
                if (again != null) out = MediaDetails.merge(again, out)
            }
            out
        }
        Kind.MOVIE, Kind.SERIES -> tmdb(r)
    }

    // region AniList

    private suspend fun aniListById(id: Int): MediaDetails? =
        ani("query(\$id:Int){Media(id:\$id,isAdult:false){${MediaDetails.ANILIST_FIELDS}}}", JSONObject().put("id", id))
            ?.optJSONObject("Media")?.let { MediaDetails.fromAniList(it) }

    private suspend fun aniListFor(r: Request): MediaDetails? {
        r.aniListId?.let { return aniListById(it) }
        if (r.kind == Kind.ANIME && r.malId != null) {
            val m = ani("query(\$id:Int){Media(idMal:\$id,type:ANIME,isAdult:false){${MediaDetails.ANILIST_FIELDS}}}", JSONObject().put("id", r.malId))
            m?.optJSONObject("Media")?.let { MediaDetails.fromAniList(it) }?.let { return it }
        }
        val clean = dev.asfakul.yumeiro.online.anime.AnimeIds.cleanTitle(r.title).ifBlank { return null }
        val type = if (r.kind == Kind.ANIME) "ANIME" else "MANGA"
        val formats = when (r.kind) { Kind.NOVEL -> JSONArray(listOf("NOVEL")); Kind.MANGA -> JSONArray(listOf("MANGA", "ONE_SHOT")); else -> null }
        val q = "query(\$s:String,\$t:MediaType,\$f:[MediaFormat]){Page(perPage:8){media(search:\$s,type:\$t,format_in:\$f,isAdult:false){id format title{romaji english native} synonyms startDate{year} seasonYear popularity}}}"
        val v = JSONObject().put("s", clean).put("t", type).apply { if (formats != null) put("f", formats) }
        val list = ani(q, v)?.optJSONObject("Page")?.optJSONArray("media") ?: return null
        val cands = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { o ->
            val t = o.optJSONObject("title")
            val names = listOfNotNull(t?.optString("english"), t?.optString("romaji"), t?.optString("native")) +
                (o.optJSONArray("synonyms")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty())
            val mains = listOfNotNull(t?.optString("english"), t?.optString("romaji"), t?.optString("native")).count { it.isNotBlank() && it != "null" }
            Candidate(o.optInt("id"), names.filter { it.isNotBlank() && it != "null" },
                o.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 } ?: o.optInt("seasonYear").takeIf { it > 0 }, o.optInt("popularity"), mains)
        }
        val id = pick(cands, listOf(clean) + r.altTitles, r.year)?.id ?: return null
        return aniListById(id)
    }

    /** [names]: main titles first ([main] of them), then synonyms. */
    internal data class Candidate(val id: Int, val names: List<String>, val year: Int?, val popularity: Int, val main: Int = names.size)

    /** Pure: letters and digits only, lower case ("Re:Zero − Season 2" → "rezeroseason2"). */
    internal fun norm(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Pure: how well [c] matches [want] (normalised names): 3 for a main title that is the same, 1.5 for a synonym that
     * is the same or a main title that starts with it ("Demon Slayer" → "Demon Slayer: Kimetsu no Yaiba"), 0.5 for one
     * name inside the other at a similar length, else 0 (not a match).
     */
    internal fun matchLevel(c: Candidate, want: List<String>): Double {
        var best = 0.0
        c.names.forEachIndexed { i, raw ->
            val n = norm(raw)
            if (n.isEmpty()) return@forEachIndexed
            val isMain = i < c.main
            val level = when {
                n in want -> if (isMain) 3.0 else 1.5
                isMain && want.any { w -> w.length >= 4 && n.startsWith(w) } -> 1.5
                want.any { w -> (n.contains(w) || w.contains(n)) && minOf(n.length, w.length) * 3 >= maxOf(n.length, w.length) * 2 } -> 0.5
                else -> 0.0
            }
            if (level > best) best = level
        }
        return best
    }

    /**
     * Pure: the best candidate: its match level, plus how widely known it is (log10 of popularity), minus half a point
     * per year away from [year]. Null when nothing matches, so a wrong page is never shown. A rarely-seen work that
     * lists the wanted name as a synonym loses to the famous one whose title starts with it.
     */
    internal fun pick(found: List<Candidate>, wanted: List<String>, year: Int?): Candidate? {
        val want = wanted.map(::norm).filter { it.isNotEmpty() }.distinct()
        if (want.isEmpty() || found.isEmpty()) return null
        return found.map { c -> c to matchLevel(c, want) }.filter { it.second > 0 }
            .maxByOrNull { (c, level) ->
                level + kotlin.math.log10(c.popularity.coerceAtLeast(1).toDouble()) -
                    (if (year != null && c.year != null) kotlin.math.abs(c.year - year) * 0.5 else 0.0) -
                    found.indexOf(c) * 0.001
            }?.first
    }

    // endregion

    // region MangaDex and MangaBaka

    private suspend fun mangaDex(r: Request): MediaDetails? {
        val url = "https://api.mangadex.org/manga".toHttpUrl().newBuilder()
            .addQueryParameter("title", r.title.take(120)).addQueryParameter("limit", "8")
            .addQueryParameter("includes[]", "author").addQueryParameter("includes[]", "artist")
            .addQueryParameter("contentRating[]", "safe").addQueryParameter("contentRating[]", "suggestive")
            .build().toString()
        val body = httpGet(url) ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val items = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
        val cands = items.mapIndexed { i, o ->
            val a = o.optJSONObject("attributes")
            val names = listOfNotNull(a?.optJSONObject("title")?.let { t -> t.keys().asSequence().firstOrNull()?.let { t.optString(it) } }) +
                (a?.optJSONArray("altTitles")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { t -> t.keys().asSequence().firstOrNull()?.let { k -> t.optString(k) } } } }.orEmpty())
            Candidate(i, names, a?.optInt("year")?.takeIf { it > 0 }, 1, main = 1)
        }
        val hit = pick(cands, listOf(r.title) + r.altTitles, r.year) ?: return null
        val o = items[hit.id]
        val base = MediaDetails.fromMangaDex(o, r.kind) ?: return null
        // Its related works come as ids; one call reads their names and covers.
        val rels = o.optJSONArray("relationships")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            .filter { it.optString("type") == "manga" && it.optString("related") !in setOf("doujinshi", "colored", "preserialization", "serialization") }
            .distinctBy { it.optString("id") }.take(10)
        if (rels.isEmpty()) return base
        val relUrl = "https://api.mangadex.org/manga".toHttpUrl().newBuilder().apply {
            rels.forEach { addQueryParameter("ids[]", it.optString("id")) }
            addQueryParameter("includes[]", "cover_art"); addQueryParameter("limit", "10")
            addQueryParameter("contentRating[]", "safe"); addQueryParameter("contentRating[]", "suggestive")
        }.build().toString()
        val relBody = runCatching { httpGet(relUrl) }.getOrNull() ?: return base
        return base.copy(relations = mangaDexRelated(relBody, rels.associate { it.optString("id") to it.optString("related") }))
    }

    /** Pure: MangaDex `/manga?ids[]=` answer + id→relation → related cards with covers. */
    internal fun mangaDexRelated(body: String, relationOf: Map<String, String>): List<MediaDetails.Related> {
        val data = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return (0 until data.length()).mapNotNull { data.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id")
            val a = o.optJSONObject("attributes") ?: return@mapNotNull null
            val t = a.optJSONObject("title") ?: return@mapNotNull null
            val title = t.optString("en").ifBlank { t.keys().asSequence().firstOrNull()?.let { t.optString(it) }.orEmpty() }.ifBlank { return@mapNotNull null }
            val file = o.optJSONArray("relationships")?.let { r -> (0 until r.length()).mapNotNull { r.optJSONObject(it) } }.orEmpty()
                .firstOrNull { it.optString("type") == "cover_art" }?.optJSONObject("attributes")?.optString("fileName")?.ifBlank { null }
            MediaDetails.Related(
                title, dexRelation(relationOf[id]), "MANGA", Kind.MANGA,
                file?.let { "https://uploads.mangadex.org/covers/$id/$it.256.jpg" },
            )
        }.sortedBy { MediaDetails.relationOrder(it.relation) }
    }

    /** Pure: MangaDex relation names in AniList's words. */
    internal fun dexRelation(r: String?): String? = when (r) {
        null, "" -> null
        "adapted_from", "based_on" -> "SOURCE"
        "main_story" -> "PARENT"
        "alternate_story", "alternate_version" -> "ALTERNATIVE"
        "shared_universe" -> "OTHER"
        else -> r.uppercase()
    }

    private suspend fun mangaBaka(r: Request): MediaDetails? {
        val url = "https://api.mangabaka.org/v1/series/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", r.title.take(120)).addQueryParameter("limit", "8").build().toString()
        val body = httpGet(url) ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        val items = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            .filter { o -> (o.optString("type") == "novel") == (r.kind == Kind.NOVEL) }
        val cands = items.mapIndexed { i, o ->
            val sec = o.optJSONObject("secondary_titles")
            val names = listOfNotNull(o.optString("title"), o.optString("romanized_title"), o.optString("native_title")) +
                sec?.keys()?.asSequence()?.toList().orEmpty().flatMap { k -> sec!!.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("title") } }.orEmpty() }
            Candidate(i, names.filter { it.isNotBlank() && it != "null" }, o.optString("year").toIntOrNull(), 1, main = 3)
        }
        val hit = pick(cands, listOf(r.title) + r.altTitles, r.year) ?: return null
        return MediaDetails.fromMangaBaka(items[hit.id], r.kind)
    }

    // endregion

    // region TMDB (Yumeiro Cloud)

    private suspend fun tmdb(r: Request): MediaDetails? {
        val kind = if (r.kind == Kind.MOVIE) "movie" else "tv"
        var id = r.tmdbId
        var hit: dev.asfakul.yumeiro.sources.hub.HubDiscover.Item? = null
        if (id == null && r.imdbId != null) id = runCatching { dev.asfakul.yumeiro.sources.lookup.StreamLookup.tmdbForImdb(r.imdbId, kind == "tv") }.getOrNull()
        if (id == null) {
            val clean = r.title.trim().ifBlank { return null }
            val body = hubGet("/search?q=${java.net.URLEncoder.encode(clean, "UTF-8")}") ?: throw java.io.IOException("hub search failed")
            val items = dev.asfakul.yumeiro.sources.hub.HubDiscover.parsePage(body)?.items.orEmpty().filter { it.kind == kind }
            val cands = items.mapIndexed { i, it -> Candidate(i, listOf(it.title), it.year, it.votes ?: 1) }
            hit = pick(cands, listOf(clean) + r.altTitles, r.year)?.let { items[it.id] } ?: return null
            id = hit.id.toInt()
        }
        val tid = id
        return coroutineScope {
            val recs = async { runCatching { hubGet("/recommend?type=$kind&id=$tid")?.let { MediaDetails.hubRecommendations(it) } }.getOrNull().orEmpty() }
            val body = hubGet("/title?type=$kind&id=$tid") ?: throw java.io.IOException("hub title failed")
            MediaDetails.fromHub(body, kind)?.let { d ->
                // r42: the search hit's pictures when the title answer names none.
                d.copy(recommendations = recs.await(), poster = d.poster ?: hit?.poster?.takeIf { it.startsWith("https://") }, backdrop = d.backdrop ?: hit?.backdrop)
            }
        }
    }

    // endregion

    // region ranking lists ("#3 most popular all time" opens the list it ranks in)

    private val rankingMemory = ConcurrentHashMap<String, List<MediaDetails.Related>>()

    /** Pure: the AniList query variables for the list a [ranking] belongs to. */
    internal fun rankingVars(ranking: MediaDetails.Ranking, kind: Kind, page: Int): JSONObject = JSONObject()
        .put("t", if (kind == Kind.ANIME) "ANIME" else "MANGA")
        .put("sort", JSONArray(listOf(if (ranking.type == "POPULAR") "POPULARITY_DESC" else "SCORE_DESC")))
        .put("page", page)
        .apply {
            val f = ranking.format ?: when (kind) { Kind.NOVEL -> "NOVEL"; else -> null }
            if (f != null) put("f", JSONArray(listOf(f)))
            if (!ranking.allTime) { ranking.season?.let { put("season", it) }; ranking.year?.let { put("year", it) } }
        }

    /** Up to 50 titles of the list [ranking] ranks in, best first (remembered while the app runs). */
    suspend fun rankingList(ranking: MediaDetails.Ranking, kind: Kind, page: Int = 1): List<MediaDetails.Related> {
        val v = rankingVars(ranking, kind, page)
        val key = v.toString()
        rankingMemory[key]?.let { return it }
        val q = "query(\$t:MediaType,\$sort:[MediaSort],\$f:[MediaFormat],\$season:MediaSeason,\$year:Int,\$page:Int){Page(page:\$page,perPage:50){media(type:\$t,sort:\$sort,format_in:\$f,season:\$season,seasonYear:\$year,isAdult:false){id type format status title{userPreferred} coverImage{large} averageScore}}}"
        val list = ani(q, v)?.optJSONObject("Page")?.optJSONArray("media") ?: return emptyList()
        val out = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { n ->
            val title = n.optJSONObject("title")?.optString("userPreferred")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val f = n.optString("format").takeIf { it.isNotBlank() && it != "null" }
            MediaDetails.Related(title, null, f, if (n.optString("type") == "ANIME") Kind.ANIME else if (f == "NOVEL") Kind.NOVEL else Kind.MANGA,
                n.optJSONObject("coverImage")?.optString("large")?.takeIf { it.startsWith("https://") }, aniListId = n.optInt("id").takeIf { it > 0 },
                score = n.optInt("averageScore").takeIf { it > 0 }, status = n.optString("status").takeIf { it.isNotBlank() && it != "null" })
        }
        if (out.isNotEmpty()) rankingMemory[key] = out
        return out
    }

    // endregion

    // region saved answers (files/media-details; public metadata only, file names are hashes)

    private fun dir(c: Context) = File(c.applicationContext.filesDir, "media-details")
    private fun fileOf(c: Context, key: String): File {
        val h = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        return File(dir(c), "$h.json")
    }

    /** (saved at, details or null for "nothing matched"), or null when nothing is saved. */
    private fun read(c: Context, key: String): Pair<Long, MediaDetails?>? = runCatching {
        val f = fileOf(c, key)
        if (!f.isFile) return null
        val o = JSONObject(f.readText())
        val at = o.optLong("at")
        if (o.optBoolean("none")) at to null else at to json.decodeFromString(MediaDetails.serializer(), o.getJSONObject("d").toString())
    }.getOrNull()

    private fun write(c: Context, key: String, d: MediaDetails?, at: Long) {
        runCatching {
            val f = fileOf(c, key)
            f.parentFile?.mkdirs()
            val o = JSONObject().put("at", at)
            if (d == null) o.put("none", true) else o.put("d", JSONObject(json.encodeToString(MediaDetails.serializer(), d)))
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(o.toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
        trim(c)
    }

    /** Keeps the folder under 600 answers (oldest go first). */
    private fun trim(c: Context) {
        val files = dir(c).listFiles()?.filter { it.name.endsWith(".json") } ?: return
        if (files.size <= 600) return
        files.sortedBy { it.lastModified() }.take(files.size - 500).forEach { it.delete() }
    }

    /** Tests only. */
    internal fun clearMemory() { memory.clear(); rankingMemory.clear(); pausedUntil = 0L; lastAniAt = 0L }

    // endregion
}
