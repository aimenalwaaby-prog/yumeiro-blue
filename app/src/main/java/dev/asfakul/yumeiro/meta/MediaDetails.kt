/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.meta

import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject

/**
 * r41 item 63: everything a title page shows about a work, whichever service told us. One shape for anime,
 * manga, novels, films and series, so one set of glass cards draws all of them. Kept on the phone as JSON
 * ([MediaDetailService]) so a downloaded title's page is complete offline.
 */
@Serializable
data class MediaDetails(
    val kind: Kind,
    /** Which services filled this in, first one first ("AniList", "MangaDex", "MangaBaka", "TMDB"). */
    val sources: List<String> = emptyList(),
    val aniListId: Int? = null,
    val malId: Int? = null,
    val mangaDexId: String? = null,
    val mangaBakaId: Int? = null,
    val tmdbId: Int? = null,
    val tmdbKind: String? = null,
    /** 0–100. */
    val score: Int? = null,
    val popularity: Int? = null,
    val favourites: Int? = null,
    val rankings: List<Ranking> = emptyList(),
    /** WINTER / SPRING / SUMMER / FALL. */
    val season: String? = null,
    val seasonYear: Int? = null,
    val startYear: Int? = null,
    val format: String? = null,
    /** What it was adapted from (AniList MediaSource): ORIGINAL, MANGA, LIGHT_NOVEL, WEB_NOVEL, … */
    val origin: String? = null,
    val episodes: Int? = null,
    val durationMin: Int? = null,
    val chapters: Int? = null,
    val volumes: Int? = null,
    /** FINISHED / RELEASING / NOT_YET_RELEASED / CANCELLED / HIATUS. */
    val status: String? = null,
    val synopsis: String? = null,
    val genres: List<String> = emptyList(),
    val tags: List<MediaTag> = emptyList(),
    val titles: AltTitles = AltTitles(),
    val characters: List<Character> = emptyList(),
    val staff: List<Credit> = emptyList(),
    val studios: List<String> = emptyList(),
    val relations: List<Related> = emptyList(),
    val recommendations: List<Related> = emptyList(),
    /** Live action (TMDB). */
    val cast: List<Credit> = emptyList(),
    val crew: List<Credit> = emptyList(),
    val demographic: String? = null,
    val country: String? = null,
    /** AniList's cover colour (#rrggbb), used before the poster has been sampled. */
    val color: String? = null,
    /** r42: the provider's poster and wide backdrop (https only), drawn by the Telegram banner and details. */
    val poster: String? = null,
    val backdrop: String? = null,
    /** r42: 1 once answers carry [poster] / [backdrop]; an older saved answer for a film, series or anime is refetched. */
    val artV: Int = 0,
    val fetchedAt: Long = 0L,
) {
    enum class Kind { ANIME, MANGA, NOVEL, MOVIE, SERIES }

    @Serializable data class Ranking(val rank: Int, val type: String, val allTime: Boolean, val context: String, val format: String? = null, val season: String? = null, val year: Int? = null)
    @Serializable data class MediaTag(val name: String, val rank: Int = 0, val spoiler: Boolean = false)
    @Serializable data class AltTitles(val romaji: String? = null, val english: String? = null, val native: String? = null, val synonyms: List<String> = emptyList()) {
        val isEmpty: Boolean get() = romaji == null && english == null && native == null && synonyms.isEmpty()
    }
    @Serializable data class Character(val name: String, val role: String? = null, val image: String? = null, val voiceActor: String? = null, val voiceImage: String? = null)
    @Serializable data class Credit(val name: String, val role: String? = null, val image: String? = null)
    @Serializable data class Related(
        val title: String, val relation: String? = null, val format: String? = null, val kind: Kind? = null,
        val cover: String? = null, val aniListId: Int? = null, val tmdbId: Int? = null, val score: Int? = null, val status: String? = null,
    )

    /** True when a page has something to show beyond what the source page already had. */
    val hasAnything: Boolean get() = score != null || rankings.isNotEmpty() || characters.isNotEmpty() || staff.isNotEmpty() ||
        relations.isNotEmpty() || recommendations.isNotEmpty() || tags.isNotEmpty() || cast.isNotEmpty() || !titles.isEmpty

    companion object {
        // region AniList (pure)

        /** The AniList Media fields a page needs; one call per title. Adult works are never asked for. */
        const val ANILIST_FIELDS = "id idMal type format status(version:2) description(asHtml:false) season seasonYear startDate{year} " +
            "episodes duration chapters volumes source(version:3) averageScore meanScore popularity favourites countryOfOrigin isAdult " +
            "genres synonyms title{romaji english native} coverImage{extraLarge large color} bannerImage " +
            "studios{edges{isMain node{name isAnimationStudio}}} tags{name rank isMediaSpoiler isAdult} " +
            "rankings{rank type allTime season year context format} " +
            "characters(sort:[ROLE,RELEVANCE],perPage:24){edges{role node{name{full} image{medium}} voiceActors(language:JAPANESE,sort:RELEVANCE){name{full} image{medium}}}} " +
            "staff(sort:RELEVANCE,perPage:16){edges{role node{name{full} image{medium}}}} " +
            "relations{edges{relationType(version:2) node{id type format status isAdult title{userPreferred} coverImage{medium} averageScore}}} " +
            "recommendations(sort:RATING_DESC,perPage:15){nodes{rating mediaRecommendation{id type format status isAdult title{userPreferred} coverImage{large} averageScore}}}"

        private fun JSONObject.s(k: String): String? = optString(k).takeIf { has(k) && !isNull(k) && it.isNotBlank() && it != "null" }
        private fun JSONObject.i(k: String): Int? = if (has(k) && !isNull(k)) optInt(k).takeIf { it > 0 } else null
        private fun JSONArray?.objs(): List<JSONObject> = this?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        private fun JSONArray?.strs(): List<String> = this?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() && s != "null" } } }.orEmpty()

        /** AniList's description uses a little HTML (<br>, <i>) and "(Source: …)" notes; plain text for the page. */
        private val BR = Regex("(?i)<br\\s*/?>")
        private val TAG = Regex("<[^>]+>")
        private val GAPS = Regex("\\n{3,}")
        private val MD_LINK = Regex("\\[([^]]+)]\\([^)]+\\)")
        fun cleanSynopsis(raw: String?): String? = raw
            ?.replace(BR, "\n")
            ?.replace(TAG, "")
            ?.replace("&amp;", "&")?.replace("&quot;", "\"")?.replace("&#039;", "'")?.replace("&lt;", "<")?.replace("&gt;", ">")
            ?.replace(GAPS, "\n\n")
            ?.trim()?.ifBlank { null }

        private fun kindOf(type: String?, format: String?): Kind? = when {
            type == "ANIME" -> Kind.ANIME
            type == "MANGA" && format == "NOVEL" -> Kind.NOVEL
            type == "MANGA" -> Kind.MANGA
            else -> null
        }

        /** Pure: an AniList `Media` object → [MediaDetails], or null for an adult work or a broken answer. */
        fun fromAniList(m: JSONObject, now: Long = System.currentTimeMillis()): MediaDetails? {
            val id = m.i("id") ?: return null
            if (m.optBoolean("isAdult")) return null
            val format = m.s("format")
            val kind = kindOf(m.s("type"), format) ?: return null
            val t = m.optJSONObject("title")
            val chars = m.optJSONObject("characters")?.optJSONArray("edges").objs().mapNotNull { e ->
                val n = e.optJSONObject("node") ?: return@mapNotNull null
                val name = n.optJSONObject("name")?.s("full") ?: return@mapNotNull null
                val va = e.optJSONArray("voiceActors").objs().firstOrNull()
                Character(name, e.s("role"), n.optJSONObject("image")?.s("medium"), va?.optJSONObject("name")?.s("full"), va?.optJSONObject("image")?.s("medium"))
            }
            val staff = m.optJSONObject("staff")?.optJSONArray("edges").objs().mapNotNull { e ->
                val n = e.optJSONObject("node") ?: return@mapNotNull null
                val name = n.optJSONObject("name")?.s("full") ?: return@mapNotNull null
                Credit(name, e.s("role"), n.optJSONObject("image")?.s("medium"))
            }.distinctBy { it.name + "|" + it.role }
            val studioEdges = m.optJSONObject("studios")?.optJSONArray("edges").objs()
            // The studio that made it (AniList "main" studios) rather than every producer and licensor.
            val mainEdges = studioEdges.filter { it.optBoolean("isMain") }.ifEmpty { studioEdges.filter { it.optJSONObject("node")?.optBoolean("isAnimationStudio") == true } }
            val studios = mainEdges.ifEmpty { studioEdges }.mapNotNull { it.optJSONObject("node")?.s("name") }.distinct().take(6)
            val relations = m.optJSONObject("relations")?.optJSONArray("edges").objs().mapNotNull { e ->
                val n = e.optJSONObject("node") ?: return@mapNotNull null
                if (n.optBoolean("isAdult")) return@mapNotNull null
                val title = n.optJSONObject("title")?.s("userPreferred") ?: return@mapNotNull null
                Related(title, e.s("relationType"), n.s("format"), kindOf(n.s("type"), n.s("format")), n.optJSONObject("coverImage")?.s("medium"),
                    aniListId = n.i("id"), score = n.i("averageScore"), status = n.s("status"))
            }.sortedBy { relationOrder(it.relation) }
            val recs = m.optJSONObject("recommendations")?.optJSONArray("nodes").objs().mapNotNull { r ->
                val n = r.optJSONObject("mediaRecommendation") ?: return@mapNotNull null
                if (n.optBoolean("isAdult")) return@mapNotNull null
                val title = n.optJSONObject("title")?.s("userPreferred") ?: return@mapNotNull null
                Related(title, null, n.s("format"), kindOf(n.s("type"), n.s("format")), n.optJSONObject("coverImage")?.s("large"),
                    aniListId = n.i("id"), score = n.i("averageScore"), status = n.s("status"))
            }
            val tags = m.optJSONArray("tags").objs().filter { !it.optBoolean("isAdult") }.mapNotNull { o ->
                o.s("name")?.let { MediaTag(it, o.optInt("rank"), o.optBoolean("isMediaSpoiler")) }
            }.sortedByDescending { it.rank }
            val rankings = m.optJSONArray("rankings").objs().mapNotNull { r ->
                val rank = r.i("rank") ?: return@mapNotNull null
                val type = r.s("type") ?: return@mapNotNull null
                Ranking(rank, type, r.optBoolean("allTime"), r.s("context") ?: "", r.s("format"), r.s("season"), r.i("year"))
            }.sortedWith(compareByDescending<Ranking> { it.allTime }.thenBy { it.type }.thenBy { it.rank })
            return MediaDetails(
                kind = kind, sources = listOf("AniList"), aniListId = id, malId = m.i("idMal"),
                score = m.i("averageScore") ?: m.i("meanScore"), popularity = m.i("popularity"), favourites = m.i("favourites"),
                rankings = rankings, season = m.s("season"), seasonYear = m.i("seasonYear"), startYear = m.optJSONObject("startDate")?.i("year"),
                format = format, origin = m.s("source"), episodes = m.i("episodes"), durationMin = m.i("duration"),
                chapters = m.i("chapters"), volumes = m.i("volumes"), status = m.s("status"), synopsis = cleanSynopsis(m.s("description")),
                genres = m.optJSONArray("genres").strs().filter { it != "Hentai" && it != "Ecchi" }, tags = tags,
                titles = AltTitles(t?.s("romaji"), t?.s("english"), t?.s("native"), m.optJSONArray("synonyms").strs().distinct().take(10)),
                characters = chars, staff = staff, studios = studios, relations = relations, recommendations = recs,
                country = m.s("countryOfOrigin"), color = m.optJSONObject("coverImage")?.s("color"),
                poster = m.optJSONObject("coverImage")?.let { it.s("extraLarge") ?: it.s("large") }?.takeIf { it.startsWith("https://") },
                backdrop = m.s("bannerImage")?.takeIf { it.startsWith("https://") }, artV = 1, fetchedAt = now,
            )
        }

        /** Sequels and prequels first, then the source and adaptations, then the rest. */
        fun relationOrder(r: String?): Int = when (r) {
            "PREQUEL" -> 0; "SEQUEL" -> 1; "PARENT" -> 2; "SOURCE" -> 3; "ADAPTATION" -> 4; "SIDE_STORY" -> 5
            "SPIN_OFF" -> 6; "ALTERNATIVE" -> 7; "SUMMARY" -> 8; "COMPILATION" -> 9; "CHARACTER" -> 10; else -> 11
        }

        // endregion

        // region MangaDex (pure)

        /** Pure: one MangaDex `/manga` entry (with author/artist includes) → a partial [MediaDetails]. */
        fun fromMangaDex(o: JSONObject, kind: Kind, now: Long = System.currentTimeMillis()): MediaDetails? {
            val id = o.s("id") ?: return null
            val a = o.optJSONObject("attributes") ?: return null
            if (a.s("contentRating") == "pornographic" || a.s("contentRating") == "erotica") return null
            fun loc(x: JSONObject?): String? = x?.let { it.s("en") ?: it.keys().asSequence().firstOrNull()?.let { k -> it.s(k) } }
            val alt = a.optJSONArray("altTitles").objs()
            val lang = a.s("originalLanguage")
            val native = alt.firstNotNullOfOrNull { t -> lang?.let { t.s(it) } }
            val romaji = alt.firstNotNullOfOrNull { t -> lang?.let { t.s("$it-ro") } }
            val english = alt.firstNotNullOfOrNull { it.s("en") }
            val synonyms = alt.mapNotNull { t -> t.keys().asSequence().firstOrNull()?.let { t.s(it) } }.filter { it != native && it != romaji && it != english }.distinct().take(10)
            val tags = a.optJSONArray("tags").objs().mapNotNull { t ->
                val n = loc(t.optJSONObject("attributes")?.optJSONObject("name")) ?: return@mapNotNull null
                n to (t.optJSONObject("attributes")?.s("group") ?: "")
            }
            val rels = o.optJSONArray("relationships").objs()
            val staff = rels.filter { it.s("type") == "author" || it.s("type") == "artist" }.mapNotNull { r ->
                r.optJSONObject("attributes")?.s("name")?.let { Credit(it, if (r.s("type") == "author") "Story" else "Art") }
            }.distinctBy { it.name + it.role }
            return MediaDetails(
                kind = kind, sources = listOf("MangaDex"), mangaDexId = id,
                status = when (a.s("status")) { "ongoing" -> "RELEASING"; "completed" -> "FINISHED"; "hiatus" -> "HIATUS"; "cancelled" -> "CANCELLED"; else -> null },
                synopsis = loc(a.optJSONObject("description"))?.let(::cleanMarkdown), startYear = a.i("year"),
                chapters = a.s("lastChapter")?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 && a.s("status") == "completed" },
                volumes = a.s("lastVolume")?.toDoubleOrNull()?.toInt()?.takeIf { it > 0 && a.s("status") == "completed" },
                genres = tags.filter { it.second == "genre" }.map { it.first },
                tags = tags.filter { it.second != "genre" }.map { MediaTag(it.first) },
                titles = AltTitles(romaji, english, native, synonyms), staff = staff,
                demographic = a.s("publicationDemographic")?.replaceFirstChar { it.uppercase() }, country = lang?.uppercase(), fetchedAt = now,
            )
        }

        /** MangaDex descriptions carry markdown links and a "---" footer of links; keep the story. */
        fun cleanMarkdown(s: String): String? = s.substringBefore("\n---").replace(MD_LINK, "$1").replace("**", "").trim().ifBlank { null }

        // endregion

        // region MangaBaka (pure)

        /** Pure: one MangaBaka series → a partial [MediaDetails] (score, titles, genres, tags, totals, author, artist). */
        fun fromMangaBaka(o: JSONObject, kind: Kind, now: Long = System.currentTimeMillis()): MediaDetails? {
            val id = o.optString("id").toIntOrNull() ?: return null
            if (o.s("content_rating") == "pornographic" || o.s("content_rating") == "erotica") return null
            val sec = o.optJSONObject("secondary_titles")
            val english = sec?.optJSONArray("en").objs().firstNotNullOfOrNull { it.s("title") }
            val synonyms = sec?.keys()?.asSequence()?.toList().orEmpty().flatMap { k -> sec!!.optJSONArray(k).objs().mapNotNull { it.s("title") } }.distinct().take(10)
            val staff = o.optJSONArray("authors").strs().map { Credit(it, "Story") } + o.optJSONArray("artists").strs().map { Credit(it, "Art") }
            val status = when (o.s("status")) { "releasing" -> "RELEASING"; "completed" -> "FINISHED"; "hiatus" -> "HIATUS"; "cancelled" -> "CANCELLED"; "upcoming" -> "NOT_YET_RELEASED"; else -> null }
            return MediaDetails(
                kind = kind, sources = listOf("MangaBaka"), mangaBakaId = id,
                aniListId = o.optJSONObject("source")?.optJSONObject("anilist")?.i("id"),
                score = o.optDouble("rating").takeIf { !it.isNaN() && it > 0 }?.let { kotlin.math.round(it).toInt() },
                status = status, synopsis = o.s("description")?.let(::cleanSynopsis), startYear = o.optString("year").toIntOrNull(),
                chapters = o.optString("total_chapters").toIntOrNull()?.takeIf { it > 0 && status == "FINISHED" },
                volumes = o.optString("final_volume").toIntOrNull()?.takeIf { it > 0 && status == "FINISHED" },
                format = o.s("type")?.uppercase(),
                genres = o.optJSONArray("genres").strs().filter { it != "hentai" }.map { g -> g.split('_', ' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) } },
                tags = o.optJSONArray("tags").strs().map { MediaTag(it) },
                titles = AltTitles(o.s("romanized_title"), english ?: o.s("title"), o.s("native_title"), synonyms), staff = staff,
                country = o.s("original_language")?.uppercase(), fetchedAt = now,
            )
        }

        // endregion

        // region TMDB through Yumeiro Cloud (pure)

        /** Pure: the hub's `/title` answer (TMDB) → [MediaDetails] with Cast & Crew for live action. */
        fun fromHub(body: String, kind: String, now: Long = System.currentTimeMillis()): MediaDetails? {
            val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
            val id = o.i("tmdb") ?: return null
            val rating = o.optDouble("rating").takeIf { !it.isNaN() && it > 0 }
            val seasons = o.optJSONArray("seasons").objs()
            return MediaDetails(
                kind = if (kind == "movie") Kind.MOVIE else Kind.SERIES, sources = listOf("TMDB"), tmdbId = id, tmdbKind = kind,
                score = rating?.let { kotlin.math.round(it * 10).toInt() }, popularity = o.i("votes"),
                format = if (kind == "movie") "MOVIE" else "TV", startYear = o.i("year"), durationMin = o.i("runtime"),
                episodes = seasons.sumOf { it.optInt("count") }.takeIf { it > 0 }, synopsis = o.s("overview"),
                genres = o.optJSONArray("genres").strs(), tags = o.optJSONArray("keywords").strs().map { MediaTag(it) },
                titles = AltTitles(english = o.s("title"), native = o.s("original")?.takeIf { it != o.s("title") }),
                studios = o.optJSONArray("companies").objs().mapNotNull { it.s("name") }.take(6),
                cast = o.optJSONArray("cast").objs().mapNotNull { c -> c.s("name")?.let { Credit(it, c.s("role"), c.s("photo")) } },
                crew = o.optJSONArray("crew").objs().mapNotNull { c -> c.s("name")?.let { Credit(it, c.s("job"), c.s("photo")) } },
                poster = o.s("poster")?.takeIf { it.startsWith("https://") }, backdrop = o.s("backdrop")?.takeIf { it.startsWith("https://") },
                artV = 1, fetchedAt = now,
            )
        }

        /** Pure: the hub's `/recommend` page → "More like this" cards. */
        fun hubRecommendations(body: String): List<Related> =
            dev.asfakul.yumeiro.sources.hub.HubDiscover.parsePage(body)?.items.orEmpty().map { i ->
                Related(i.title, null, if (i.kind == "movie") "MOVIE" else "TV", if (i.kind == "movie") Kind.MOVIE else Kind.SERIES, i.poster,
                    tmdbId = i.id.toInt(), score = i.rating?.let { kotlin.math.round(it * 10).toInt() })
            }.take(15)

        // endregion

        /**
         * Pure: [primary] with its gaps filled from [extra] (AniList first; MangaDex / MangaBaka add alternative
         * titles, tags, relations and staff when AniList's entry is partial). Nothing [primary] has is replaced.
         */
        fun merge(primary: MediaDetails, extra: MediaDetails?): MediaDetails {
            if (extra == null) return primary
            val t = primary.titles
            val titles = AltTitles(
                t.romaji ?: extra.titles.romaji, t.english ?: extra.titles.english, t.native ?: extra.titles.native,
                (t.synonyms + extra.titles.synonyms).distinctBy { it.lowercase() }.filter { s -> listOf(t.romaji, t.english, t.native).none { it.equals(s, true) } }.take(12),
            )
            return primary.copy(
                sources = (primary.sources + extra.sources).distinct(),
                aniListId = primary.aniListId ?: extra.aniListId, mangaDexId = primary.mangaDexId ?: extra.mangaDexId,
                mangaBakaId = primary.mangaBakaId ?: extra.mangaBakaId, tmdbId = primary.tmdbId ?: extra.tmdbId, tmdbKind = primary.tmdbKind ?: extra.tmdbKind,
                score = primary.score ?: extra.score, popularity = primary.popularity ?: extra.popularity, favourites = primary.favourites ?: extra.favourites,
                format = primary.format ?: extra.format, origin = primary.origin ?: extra.origin, status = primary.status ?: extra.status,
                startYear = primary.startYear ?: extra.startYear, episodes = primary.episodes ?: extra.episodes, durationMin = primary.durationMin ?: extra.durationMin,
                chapters = primary.chapters ?: extra.chapters, volumes = primary.volumes ?: extra.volumes,
                synopsis = primary.synopsis ?: extra.synopsis, genres = primary.genres.ifEmpty { extra.genres },
                tags = if (primary.tags.size >= 5) primary.tags else (primary.tags + extra.tags).distinctBy { it.name.lowercase() }.take(30),
                titles = titles, staff = primary.staff.ifEmpty { extra.staff }, studios = primary.studios.ifEmpty { extra.studios },
                relations = primary.relations.ifEmpty { extra.relations }, recommendations = primary.recommendations.ifEmpty { extra.recommendations },
                cast = primary.cast.ifEmpty { extra.cast }, crew = primary.crew.ifEmpty { extra.crew },
                demographic = primary.demographic ?: extra.demographic, country = primary.country ?: extra.country,
                poster = primary.poster ?: extra.poster, backdrop = primary.backdrop ?: extra.backdrop, artV = maxOf(primary.artV, extra.artV),
            )
        }

        /** Pure: a readable label for an AniList enum such as LIGHT_NOVEL or NOT_YET_RELEASED. */
        fun label(raw: String?): String? = raw?.takeIf { it.isNotBlank() }?.let {
            when (it) {
                "TV" -> "TV"; "TV_SHORT" -> "TV Short"; "OVA" -> "OVA"; "ONA" -> "ONA"; "ONE_SHOT" -> "One-shot"
                "NOT_YET_RELEASED" -> "Not yet aired"; "RELEASING" -> "Releasing"; "FINISHED" -> "Finished"
                else -> it.lowercase().split('_').joinToString(" ").replaceFirstChar(Char::uppercase)
            }
        }
    }
}
