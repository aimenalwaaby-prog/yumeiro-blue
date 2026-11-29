/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.search

import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import dev.asfakul.yumeiro.sources.hub.HubDiscover.toOnlineItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * R28 item 42, the catalogue lane: the filters are sent to the catalogues themselves, so results come back already
 * filtered, sorted by real popularity / score / trend, and work with no words typed (browse by filters).
 *  - anime: AniList GraphQL (Page.media), every filter has an AniList argument;
 *  - movies and series: the Yumeiro catalogue (TMDB through Yumeiro Cloud): /discover with genres, services, years,
 *    lowest score and sort when there are no words; /search with the words, then the same filters checked here.
 * A filter one catalogue can't express makes that catalogue sit out (never "close enough" results); [Result.skipped]
 * says which and why so the screen can tell people. Network through MetaCache's replaceable calls → unit tested.
 */
object CatalogueSearch {
    enum class From { ANILIST, TMDB }
    /** Why a catalogue sat out (the screen words it). */
    enum class Skip { ANIME_SERVICES, TMDB_ANIME_ONLY, TMDB_SERVICES_WITH_WORDS, TMDB_SERIES_STATUS }

    data class Hit(
        val item: OnlineItem, val from: From, val year: Int?, val score: Double?, val status: SearchFilters.Status?,
        val format: SearchFilters.Format?, val episodes: Int?, val popularity: Int?, val genres: List<String>,
        /** AniList id (anime hits): the title is found in the catalogue or the extensions when opened. */
        val aniId: Int? = null,
    )

    data class Result(val hits: List<Hit>, val skipped: Set<Skip>, val failed: Set<From>)

    // region AniList

    const val ANI_QUERY = "query(\$page:Int,\$search:String,\$sort:[MediaSort],\$status:[MediaStatus],\$format:[MediaFormat]," +
        "\$genre:[String],\$after:FuzzyDateInt,\$before:FuzzyDateInt,\$season:MediaSeason,\$score:Int,\$epMin:Int,\$epMax:Int){" +
        "Page(page:\$page,perPage:30){pageInfo{hasNextPage}media(type:ANIME,isAdult:false,search:\$search,sort:\$sort," +
        "status_in:\$status,format_in:\$format,genre_in:\$genre,startDate_greater:\$after,startDate_lesser:\$before," +
        "season:\$season,averageScore_greater:\$score,episodes_greater:\$epMin,episodes_lesser:\$epMax){" +
        "id title{romaji english} format status season seasonYear startDate{year} averageScore popularity episodes " +
        "coverImage{large} genres}}}"

    private fun aniSort(s: SearchFilters.Sort, words: Boolean) = when (s) {
        SearchFilters.Sort.BEST -> if (words) "SEARCH_MATCH" else "POPULARITY_DESC"
        SearchFilters.Sort.POPULAR -> "POPULARITY_DESC"
        SearchFilters.Sort.TOP_RATED -> "SCORE_DESC"
        SearchFilters.Sort.NEWEST -> "START_DATE_DESC"
        SearchFilters.Sort.OLDEST -> "START_DATE"
        SearchFilters.Sort.TRENDING -> "TRENDING_DESC"
        SearchFilters.Sort.A_Z -> "TITLE_ROMAJI"
        SearchFilters.Sort.Z_A -> "TITLE_ROMAJI_DESC"
    }

    private val ANI_STATUS = mapOf(
        SearchFilters.Status.AIRING to "RELEASING", SearchFilters.Status.FINISHED to "FINISHED",
        SearchFilters.Status.UPCOMING to "NOT_YET_RELEASED", SearchFilters.Status.CANCELLED to "CANCELLED",
        SearchFilters.Status.HIATUS to "HIATUS",
    )
    private val ANI_FORMAT = mapOf(
        SearchFilters.Format.TV to "TV", SearchFilters.Format.MOVIE to "MOVIE", SearchFilters.Format.OVA to "OVA",
        SearchFilters.Format.ONA to "ONA", SearchFilters.Format.SPECIAL to "SPECIAL", SearchFilters.Format.SHORT to "TV_SHORT",
        SearchFilters.Format.MUSIC to "MUSIC",
    )

    /** Pure → unit tested. AniList variables, or null when AniList can't answer these filters. */
    fun aniVars(words: String, filters: SearchFilters, page: Int = 1): JSONObject? {
        val f = filters.cleaned()
        // Movies / Series mean films and shows; anime is its own kind (and anime movies sit under Anime + Movie).
        if (f.kind == SearchFilters.Kind.MOVIE || f.kind == SearchFilters.Kind.SERIES) return null
        if (f.services.isNotEmpty()) return null
        val formats = f.formats.mapNotNull { ANI_FORMAT[it] }
        if (f.formats.isNotEmpty() && formats.isEmpty()) return null // only Documentary: not an anime format
        val genres = f.genres.filter { it in SearchFilters.ANILIST_GENRES }
        if (genres.size < f.genres.size) return null // a genre AniList doesn't have (Crime, Western…)
        val q = words.trim().take(80)
        if (q.isEmpty() && !f.narrows && f.sort == SearchFilters.Sort.BEST && f.kind == SearchFilters.Kind.ALL) return null
        return JSONObject().apply {
            put("page", page.coerceIn(1, 10))
            if (q.isNotEmpty()) put("search", q)
            put("sort", JSONArray(listOf(aniSort(f.sort, q.isNotEmpty()))))
            if (f.statuses.isNotEmpty()) put("status", JSONArray(SearchFilters.Status.values().filter { it in f.statuses }.map { ANI_STATUS.getValue(it) }))
            if (formats.isNotEmpty()) put("format", JSONArray(formats.sorted()))
            if (genres.isNotEmpty()) put("genre", JSONArray(genres.sorted()))
            // FuzzyDateInt is YYYYMMDD and both bounds are strict.
            f.yearFrom?.let { put("after", (it - 1) * 10000 + 1231) }
            f.yearTo?.let { put("before", (it + 1) * 10000 + 101) }
            f.season?.let { put("season", it.name) }
            f.minScore?.let { put("score", it * 10 - 1) }
            f.episodesMin?.let { put("epMin", it - 1) }
            f.episodesMax?.let { put("epMax", it + 1) }
        }
    }

    private fun wantsAnime(f: SearchFilters) = f.kind == SearchFilters.Kind.ANIME || f.season != null ||
        f.formats.any { it in setOf(SearchFilters.Format.OVA, SearchFilters.Format.ONA, SearchFilters.Format.SPECIAL, SearchFilters.Format.SHORT) }

    /** Pure → unit tested. AniList `data` → hits; broken rows are skipped, adult never passes. */
    fun aniHits(data: JSONObject?): List<Hit> {
        val arr = data?.optJSONObject("Page")?.optJSONArray("media") ?: return emptyList()
        val out = ArrayList<Hit>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optInt("id").takeIf { it > 0 } ?: continue
            val t = m.optJSONObject("title")
            val name = (t?.optString("english")?.takeIf { it.isNotBlank() && it != "null" } ?: t?.optString("romaji"))?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val fmt = m.optString("format").let { v -> ANI_FORMAT.entries.firstOrNull { it.value == v }?.key }
            val st = m.optString("status").let { v -> ANI_STATUS.entries.firstOrNull { it.value == v }?.key }
            val year = m.optInt("seasonYear").takeIf { it > 0 } ?: m.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }
            val score = m.optInt("averageScore").takeIf { it in 1..100 }?.let { it / 10.0 }
            val eps = m.optInt("episodes").takeIf { it > 0 }
            val genres = m.optJSONArray("genres")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }.orEmpty()
            val cover = m.optJSONObject("coverImage")?.optString("large")?.takeIf { it.startsWith("https://") }
            val item = OnlineItem(name = name.take(200), url = "anilist:$id", api = "AniList", posterUrl = cover,
                type = if (fmt == SearchFilters.Format.MOVIE) "Anime movie" else "Anime", score = score, year = year, episodes = eps)
            out += Hit(item, From.ANILIST, year, score, st, fmt, eps, m.optInt("popularity").takeIf { it > 0 }, genres, aniId = id)
        }
        return out
    }

    // endregion

    // region the Yumeiro catalogue (TMDB)

    private fun tmdbSort(s: SearchFilters.Sort, statuses: Set<SearchFilters.Status>) = when {
        statuses == setOf(SearchFilters.Status.UPCOMING) -> HubDiscover.Sort.UPCOMING
        s == SearchFilters.Sort.TOP_RATED -> HubDiscover.Sort.TOP
        s == SearchFilters.Sort.NEWEST -> HubDiscover.Sort.NEW
        else -> HubDiscover.Sort.POPULAR
    }

    /** The TMDB kinds these filters ask for, or why TMDB sits out. Pure → unit tested. */
    fun tmdbKinds(words: String, filters: SearchFilters): Pair<List<String>, Skip?> {
        val f = filters.cleaned()
        if (f.kind == SearchFilters.Kind.ANIME || wantsAnime(f) || f.episodesMin != null || f.episodesMax != null ||
            f.genres.any { g -> tmdbGenre("movie", g) == null && tmdbGenre("tv", g) == null } ||
            f.formats.any { it == SearchFilters.Format.MUSIC }) return emptyList<String>() to Skip.TMDB_ANIME_ONLY
        if (f.services.isNotEmpty() && words.isNotBlank()) return emptyList<String>() to Skip.TMDB_SERVICES_WITH_WORDS
        var kinds = when (f.kind) { SearchFilters.Kind.MOVIE -> listOf("movie"); SearchFilters.Kind.SERIES -> listOf("tv"); else -> listOf("movie", "tv") }
        if (f.formats.isNotEmpty()) kinds = kinds.filter { k -> if (k == "movie") SearchFilters.Format.MOVIE in f.formats || SearchFilters.Format.DOCUMENTARY in f.formats else SearchFilters.Format.TV in f.formats }
        // TMDB keeps no airing / ended state for its lists: series can only be filtered to "Upcoming".
        var skip: Skip? = null
        if (f.statuses.isNotEmpty() && f.statuses.any { it != SearchFilters.Status.UPCOMING } && "tv" in kinds) {
            kinds = kinds - "tv"; skip = Skip.TMDB_SERIES_STATUS
        }
        if (f.statuses.isNotEmpty() && f.statuses.none { it == SearchFilters.Status.UPCOMING || it == SearchFilters.Status.FINISHED }) kinds = kinds - "movie"
        return kinds to skip
    }

    fun tmdbGenre(kind: String, name: String): Int? =
        (if (kind == "movie") HubDiscover.MOVIE_GENRES else HubDiscover.TV_GENRES).firstOrNull { SearchFilters.genreMatches(name, it.second) }?.first

    /** Pure → unit tested. The /discover query for [kind], or null when a genre has no TMDB id for that kind. */
    fun tmdbQuery(kind: String, f: SearchFilters, region: String): HubDiscover.Query? {
        val genres = f.genres.map { tmdbGenre(kind, it) ?: return null } +
            (if (kind == "movie" && SearchFilters.Format.DOCUMENTARY in f.formats && SearchFilters.Format.MOVIE !in f.formats) listOf(99) else emptyList())
        return HubDiscover.Query(
            kind = kind, sort = tmdbSort(f.sort, f.statuses), genres = genres.distinct().take(3), providers = f.services.toList().take(3),
            region = region.takeIf { f.services.isNotEmpty() }, yearFrom = f.yearFrom, yearTo = f.yearTo, minRating = f.minScore,
        )
    }

    /** Pure → unit tested. A TMDB item checked against the filters the hub couldn't apply itself (words searches, status). */
    fun tmdbKeeps(i: HubDiscover.Item, f: SearchFilters, today: LocalDate): Boolean {
        if (f.yearFrom != null && (i.year == null || i.year < f.yearFrom)) return false
        if (f.yearTo != null && (i.year == null || i.year > f.yearTo)) return false
        if (f.minScore != null && (i.rating == null || i.rating < f.minScore)) return false
        if (f.genres.isNotEmpty() && !f.genres.all { g -> i.genres.any { SearchFilters.genreMatches(g, it) } }) return false
        if (f.statuses.isNotEmpty()) {
            val st = when { i.date == null -> null; i.date.isAfter(today) -> SearchFilters.Status.UPCOMING; i.kind == "movie" -> SearchFilters.Status.FINISHED; else -> null }
            if (st == null || st !in f.statuses) return false
        }
        return true
    }

    private fun tmdbHit(i: HubDiscover.Item, today: LocalDate): Hit {
        val st = when { i.date == null -> null; i.date.isAfter(today) -> SearchFilters.Status.UPCOMING; i.kind == "movie" -> SearchFilters.Status.FINISHED; else -> null }
        return Hit(i.toOnlineItem(), From.TMDB, i.year, i.rating, st, if (i.kind == "movie") SearchFilters.Format.MOVIE else SearchFilters.Format.TV,
            null, i.votes, i.genres)
    }

    // endregion

    /** Both catalogues at once; a failing one is reported, the other still answers. */
    suspend fun run(words: String, filters: SearchFilters, region: String, today: LocalDate = LocalDate.now()): Result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { coroutineScope {
        val f = filters.cleaned()
        val skipped = java.util.concurrent.ConcurrentHashMap.newKeySet<Skip>()
        val failed = java.util.concurrent.ConcurrentHashMap.newKeySet<From>()
        val aniV = aniVars(words, f)
        if (aniV == null && f.services.isNotEmpty() && f.kind != SearchFilters.Kind.MOVIE && f.kind != SearchFilters.Kind.SERIES) skipped += Skip.ANIME_SERVICES
        val ani = aniV?.let { v -> async { runCatching { aniHits(dev.asfakul.yumeiro.intel.MetaCache.aniList(ANI_QUERY, v)) }.onFailure { failed += From.ANILIST }.getOrDefault(emptyList()) } }
        val (kinds, why) = if (HubDiscover.available()) tmdbKinds(words, f) else emptyList<String>() to null
        why?.let { skipped += it }
        val q = words.trim().take(80)
        val tmdb = if (kinds.isEmpty()) null else async {
            runCatching {
                if (q.isNotEmpty()) {
                    val body = dev.asfakul.yumeiro.intel.MetaCache.hubGet("/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}") ?: throw java.io.IOException("hub")
                    HubDiscover.parsePage(body)?.items.orEmpty().filter { it.kind in kinds && (aniV == null || !it.anime) && tmdbKeeps(it, f, today) }
                } else kinds.map { k ->
                    async {
                        val query = tmdbQuery(k, f, region) ?: return@async emptyList()
                        val body = dev.asfakul.yumeiro.intel.MetaCache.hubGet(HubDiscover.path(query)) ?: throw java.io.IOException("hub")
                        HubDiscover.parsePage(body)?.items.orEmpty().filter { tmdbKeeps(it, f.copy(genres = emptySet()), today) }
                    }
                }.flatMap { it.await() }
            }.onFailure { failed += From.TMDB }.getOrDefault(emptyList()).map { tmdbHit(it, today) }
        }
        val a = ani?.await().orEmpty(); val t = tmdb?.await().orEmpty()
        Result(merge(a, t, f.sort), skipped.toSet(), failed.toSet())
    } }

    /** Pure → unit tested. One list from both catalogues, in the chosen order (match / popularity: taking turns). */
    fun merge(a: List<Hit>, b: List<Hit>, sort: SearchFilters.Sort): List<Hit> {
        val all = when (sort) {
            SearchFilters.Sort.BEST, SearchFilters.Sort.POPULAR, SearchFilters.Sort.TRENDING -> buildList {
                val n = maxOf(a.size, b.size); for (i in 0 until n) { a.getOrNull(i)?.let(::add); b.getOrNull(i)?.let(::add) }
            }
            SearchFilters.Sort.TOP_RATED -> (a + b).sortedWith(compareBy<Hit, Double?>(nullsLast<Double>()) { it.score?.let { s -> -s } })
            SearchFilters.Sort.NEWEST -> (a + b).sortedWith(compareBy<Hit, Int?>(nullsLast<Int>()) { it.year?.let { y -> -y } })
            SearchFilters.Sort.OLDEST -> (a + b).sortedWith(compareBy<Hit, Int?>(nullsLast<Int>()) { it.year })
            SearchFilters.Sort.A_Z -> (a + b).sortedWith(compareBy<Hit, String>(String.CASE_INSENSITIVE_ORDER) { SearchFilters.sortName(it.item.name) })
            SearchFilters.Sort.Z_A -> (a + b).sortedWith(compareByDescending<Hit, String>(String.CASE_INSENSITIVE_ORDER) { SearchFilters.sortName(it.item.name) })
        }
        return all.distinctBy { it.item.key }
    }

    /**
     * An anime hit → the catalogue title to open (found by name and year in the Yumeiro catalogue, the same way the
     * discovery shelves do), or null; the screen then searches the extensions for the name instead.
     */
    suspend fun openable(h: Hit): OnlineItem? {
        if (h.from == From.TMDB) return h.item
        if (!HubDiscover.available()) return null
        return runCatching {
            val body = dev.asfakul.yumeiro.intel.MetaCache.hubGet("/search?q=${java.net.URLEncoder.encode(h.item.name, "UTF-8")}") ?: return null
            val items = HubDiscover.parsePage(body)?.items.orEmpty().filter { it.anime || it.genres.any { g -> g.equals("Animation", true) } }
            val named = items.filter { norm(it.title) == norm(h.item.name) }
            (if (h.year == null) named.firstOrNull() else named.minByOrNull { i -> i.year?.let { kotlin.math.abs(it - h.year) } ?: 9 })
                ?.takeIf { h.year == null || it.year == null || kotlin.math.abs(it.year - h.year) <= 1 }?.toOnlineItem()
        }.getOrNull()
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
}
