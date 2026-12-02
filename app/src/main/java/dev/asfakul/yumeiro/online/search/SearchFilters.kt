/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.search

import dev.asfakul.yumeiro.online.OnlineItem
import org.json.JSONArray
import org.json.JSONObject

/**
 * R28 item 42 (owner 2026-11-29): advanced search filters. One set of choices drives three lanes
 * (docs: audits/AUDIT_R28_SEARCH_FILTERS.md):
 *  1. the catalogue lane ([CatalogueSearch]): AniList for anime, the Yumeiro catalogue (TMDB) for movies and series,
 *     asked with the filters themselves, so "Airing action anime from 2024 rated 7+" works with no words typed;
 *  2. the extension lane ([applyTo]): results the extensions returned are filtered and sorted here, on the phone;
 *     a result that doesn't say (no year, no score) is held back and counted, never silently treated as a match;
 *  3. the native lane ([NativeFilters]): extensions that have their own filters (Aniyomi, Mihon) get them set by name.
 *
 * Pure (no Android) → unit tested in SearchFiltersTest.
 */
data class SearchFilters(
    val sort: Sort = Sort.BEST,
    /** R31c item 9: several kinds at once (Anime + Movies); empty = every kind. [Kind.ALL] is never stored here. */
    val kinds: Set<Kind> = emptySet(),
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val statuses: Set<Status> = emptySet(),
    /** Lowest score out of 10 (1..9), or null. */
    val minScore: Int? = null,
    val formats: Set<Format> = emptySet(),
    /** Genre names as people know them ("Action", "Slice of Life"); see [GENRES]. */
    val genres: Set<String> = emptySet(),
    /** Streaming services (TMDB provider ids); the catalogue lane only, extensions don't say where a title streams. */
    val services: Set<Int> = emptySet(),
    /** Extension names; empty = every extension. */
    val extensions: Set<String> = emptySet(),
    val season: Season? = null,
    val episodesMin: Int? = null,
    val episodesMax: Int? = null,
    /** Show extension results that don't carry the information a filter needs (held back by default). */
    val showUnknown: Boolean = false,
) {
    enum class Sort { BEST, POPULAR, TOP_RATED, NEWEST, OLDEST, TRENDING, A_Z, Z_A }
    enum class Kind { ALL, ANIME, MOVIE, SERIES }
    /** True when this kind is asked for (no kind chosen = every kind). */
    fun wants(k: Kind): Boolean = kinds.isEmpty() || k in kinds
    enum class Status { AIRING, FINISHED, UPCOMING, CANCELLED, HIATUS }
    enum class Format { TV, MOVIE, OVA, ONA, SPECIAL, SHORT, MUSIC, DOCUMENTARY }
    enum class Season { WINTER, SPRING, SUMMER, FALL }

    /** Everything at its default except the sort: no result is hidden. */
    val narrows: Boolean get() = kinds.isNotEmpty() || yearFrom != null || yearTo != null || statuses.isNotEmpty() ||
        minScore != null || formats.isNotEmpty() || genres.isNotEmpty() || services.isNotEmpty() || extensions.isNotEmpty() ||
        season != null || episodesMin != null || episodesMax != null
    val active: Boolean get() = narrows || sort != Sort.BEST
    /** The badge on the Filters button. */
    val count: Int get() = (if (sort != Sort.BEST) 1 else 0) + kinds.size +
        (if (yearFrom != null || yearTo != null) 1 else 0) + statuses.size + (if (minScore != null) 1 else 0) + formats.size +
        genres.size + services.size + extensions.size + (if (season != null) 1 else 0) + (if (episodesMin != null || episodesMax != null) 1 else 0)

    /** Values off their ranges are dropped and years in the wrong order swapped, never refused. */
    fun cleaned(nowYear: Int = YEAR_MAX): SearchFilters {
        val lo = yearFrom?.takeIf { it in YEAR_MIN..nowYear + 3 }; val hi = yearTo?.takeIf { it in YEAR_MIN..nowYear + 3 }
        val (a, b) = if (lo != null && hi != null && lo > hi) hi to lo else lo to hi
        val eLo = episodesMin?.takeIf { it in 1..5000 }; val eHi = episodesMax?.takeIf { it in 1..5000 }
        val (c, d) = if (eLo != null && eHi != null && eLo > eHi) eHi to eLo else eLo to eHi
        return copy(
            kinds = kinds - Kind.ALL, yearFrom = a, yearTo = b, minScore = minScore?.takeIf { it in 1..9 },
            genres = genres.mapNotNull { g -> GENRES.firstOrNull { it.equals(g.trim(), true) } }.toSet(),
            episodesMin = c, episodesMax = d,
        )
    }

    // region the extension lane

    /** What [applyTo] did: the results to show, and how many were held back because they don't say. */
    data class Applied(val items: List<OnlineItem>, val unknown: Int, val dropped: Int)

    /**
     * Filters and sorts what the extensions returned. [meta] gives the extra facts some extensions report in search
     * (status, genres, season); [SearchMeta.of] in the app. A result that lacks a fact a filter needs counts as unknown:
     * held back unless [showUnknown], and counted so the screen can say "N don't say", with one tap to show them.
     */
    fun applyTo(items: List<OnlineItem>, meta: (OnlineItem) -> SearchMeta.Meta? = { null }): Applied {
        val f = cleaned()
        if (!f.active) return Applied(items, 0, 0)
        var unknown = 0; var dropped = 0
        val kept = ArrayList<OnlineItem>(items.size)
        for (it in items) {
            when (f.verdict(it, meta(it))) {
                Verdict.YES -> kept += it
                Verdict.UNKNOWN -> if (f.showUnknown) kept += it else unknown++
                Verdict.NO -> dropped++
            }
        }
        return Applied(f.sorted(kept, meta), unknown, dropped)
    }

    enum class Verdict { YES, NO, UNKNOWN }

    internal fun verdict(i: OnlineItem, m: SearchMeta.Meta?): Verdict {
        if (extensions.isNotEmpty() && i.api !in extensions) return Verdict.NO
        var unsure = false
        fun check(known: Boolean, ok: Boolean): Boolean { if (!known) { unsure = true; return true }; return ok }
        val fmt = formatOf(i.type)
        if (kinds.isNotEmpty()) {
            val k = kindOf(i.type)
            if (!check(k != null, k in kinds)) return Verdict.NO
        }
        if (formats.isNotEmpty() && !check(fmt != null, fmt in formats)) return Verdict.NO
        val year = i.year ?: m?.year ?: yearInName(i.name)
        if ((yearFrom != null || yearTo != null) && !check(year != null, year != null && (yearFrom == null || year >= yearFrom) && (yearTo == null || year <= yearTo))) return Verdict.NO
        if (minScore != null && !check(i.score != null, (i.score ?: 0.0) >= minScore)) return Verdict.NO
        if (statuses.isNotEmpty()) { val s = m?.status; if (!check(s != null, s in statuses)) return Verdict.NO }
        if (genres.isNotEmpty()) {
            val g = m?.genres.orEmpty()
            if (!check(g.isNotEmpty(), genres.all { want -> g.any { genreMatches(want, it) } })) return Verdict.NO
        }
        if (season != null) { val s = m?.season; if (!check(s != null, s == season)) return Verdict.NO }
        if (episodesMin != null || episodesMax != null) {
            val e = i.episodes ?: m?.episodes
            if (!check(e != null, e != null && (episodesMin == null || e >= episodesMin) && (episodesMax == null || e <= episodesMax))) return Verdict.NO
        }
        return if (unsure) Verdict.UNKNOWN else Verdict.YES
    }

    /**
     * Sorting the extension lane. BEST keeps the match order. Extensions don't report popularity or trend, so
     * POPULAR and TRENDING keep the match order there too (the catalogue lane sorts by them for real); the others
     * sort by what the result says, the ones that don't say last, in match order (stable sort).
     */
    internal fun sorted(list: List<OnlineItem>, meta: (OnlineItem) -> SearchMeta.Meta?): List<OnlineItem> = when (sort) {
        Sort.BEST, Sort.POPULAR, Sort.TRENDING -> list
        Sort.TOP_RATED -> list.sortedWith(compareBy<OnlineItem, Double?>(nullsLast<Double>()) { it.score?.let { s -> -s } })
        Sort.NEWEST -> list.sortedWith(compareBy<OnlineItem, Int?>(nullsLast<Int>()) { (it.year ?: meta(it)?.year ?: yearInName(it.name))?.let { y -> -y } })
        Sort.OLDEST -> list.sortedWith(compareBy<OnlineItem, Int?>(nullsLast<Int>()) { it.year ?: meta(it)?.year ?: yearInName(it.name) })
        Sort.A_Z -> list.sortedWith(compareBy<OnlineItem, String>(String.CASE_INSENSITIVE_ORDER) { sortName(it.name) })
        Sort.Z_A -> list.sortedWith(compareByDescending<OnlineItem, String>(String.CASE_INSENSITIVE_ORDER) { sortName(it.name) })
    }

    // endregion

    // region saving (per profile, by the screen)

    fun encode(): String = JSONObject().apply {
        put("v", 1)
        if (sort != Sort.BEST) put("sort", sort.name)
        if (kinds.isNotEmpty()) put("kinds", JSONArray(kinds.map { it.name }.sorted()))
        yearFrom?.let { put("yf", it) }; yearTo?.let { put("yt", it) }
        if (statuses.isNotEmpty()) put("st", JSONArray(statuses.map { it.name }.sorted()))
        minScore?.let { put("ms", it) }
        if (formats.isNotEmpty()) put("fm", JSONArray(formats.map { it.name }.sorted()))
        if (genres.isNotEmpty()) put("g", JSONArray(genres.sorted()))
        if (services.isNotEmpty()) put("sv", JSONArray(services.sorted()))
        if (extensions.isNotEmpty()) put("ex", JSONArray(extensions.sorted()))
        season?.let { put("se", it.name) }
        episodesMin?.let { put("e0", it) }; episodesMax?.let { put("e1", it) }
        if (showUnknown) put("un", true)
    }.toString()

    companion object {
        const val YEAR_MIN = 1900
        const val YEAR_MAX = 2100
        /** Anime (AniList) and film/series (TMDB) genres in one list; the lanes map each to their own words. */
        val GENRES = listOf(
            "Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Ecchi", "Family", "Fantasy",
            "History", "Horror", "Kids", "Mahou Shoujo", "Mecha", "Music", "Mystery", "Psychological", "Reality", "Romance",
            "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller", "War", "Western",
        )
        /** AniList's own genre words (the anime catalogue lane sends only these). */
        val ANILIST_GENRES = setOf(
            "Action", "Adventure", "Comedy", "Drama", "Ecchi", "Fantasy", "Horror", "Mahou Shoujo", "Mecha", "Music",
            "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller",
        )
        /** Other spellings extensions and TMDB use for the same genre. */
        private val ALIASES = mapOf(
            "sci-fi" to listOf("science fiction", "scifi", "sci fi", "sci-fi & fantasy"),
            "fantasy" to listOf("sci-fi & fantasy"),
            "action" to listOf("action & adventure"), "adventure" to listOf("action & adventure"),
            "war" to listOf("war & politics", "military"), "slice of life" to listOf("slice-of-life", "sliceoflife"),
            "mahou shoujo" to listOf("magical girl", "mahō shōjo", "mahou shojo"), "kids" to listOf("children", "family"),
            "psychological" to listOf("psychology"), "sports" to listOf("sport"), "romance" to listOf("romantic"),
        )

        fun genreMatches(want: String, have: String): Boolean {
            val w = want.trim().lowercase(); val h = have.trim().lowercase()
            return w == h || ALIASES[w].orEmpty().any { it == h }
        }

        fun decode(raw: String?): SearchFilters = runCatching {
            val o = JSONObject(raw ?: return SearchFilters())
            fun strs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }.orEmpty()
            fun <E : Enum<E>> one(k: String, all: Array<E>): E? = o.optString(k).takeIf { it.isNotBlank() }?.let { n -> all.firstOrNull { it.name == n } }
            fun <E : Enum<E>> set(k: String, all: Array<E>): Set<E> = strs(k).mapNotNull { n -> all.firstOrNull { it.name == n } }.toSet()
            fun int(k: String) = if (o.has(k)) o.optInt(k).takeIf { o.opt(k) is Number } else null
            SearchFilters(
                sort = one("sort", Sort.values()) ?: Sort.BEST, kinds = set("kinds", Kind.values()) + listOfNotNull(one("kind", Kind.values())),
                yearFrom = int("yf"), yearTo = int("yt"), statuses = set("st", Status.values()), minScore = int("ms"),
                formats = set("fm", Format.values()), genres = strs("g").toSet(),
                services = o.optJSONArray("sv")?.let { a -> (0 until a.length()).mapNotNull { a.optInt(it).takeIf { v -> v > 0 } } }.orEmpty().toSet(),
                extensions = strs("ex").toSet(), season = one("se", Season.values()),
                episodesMin = int("e0"), episodesMax = int("e1"), showUnknown = o.optBoolean("un"),
            ).cleaned()
        }.getOrDefault(SearchFilters())

        /** The extension's type label (OnlineRepository.typeLabel) → a format, or null when it says nothing usable. */
        fun formatOf(type: String?): Format? = when (type?.trim()?.lowercase()) {
            "movie", "anime movie" -> Format.MOVIE
            "tv series", "anime", "cartoon", "asian drama", "tv" -> Format.TV
            "ova" -> Format.OVA
            "ona" -> Format.ONA
            "special" -> Format.SPECIAL
            "tv short", "tv_short", "short" -> Format.SHORT
            "music" -> Format.MUSIC
            "documentary" -> Format.DOCUMENTARY
            else -> null
        }

        fun kindOf(type: String?): Kind? = when (type?.trim()?.lowercase()) {
            "anime", "anime movie", "ova", "ona" -> Kind.ANIME
            "movie", "documentary" -> Kind.MOVIE
            "tv series", "asian drama", "cartoon" -> Kind.SERIES
            else -> null
        }

        /** "Dune (2021)" / "Dune [2021]" → 2021. Only a bracketed year, so "2001: A Space Odyssey" is not a year. */
        fun yearInName(name: String): Int? {
            val i = name.lastIndexOfAny(charArrayOf('(', '['))
            if (i < 0) return null
            val inner = name.substring(i + 1).takeWhile { it != ')' && it != ']' }.trim()
            return inner.takeIf { it.length == 4 && it.all(Char::isDigit) }?.toInt()?.takeIf { it in YEAR_MIN..YEAR_MAX }
        }

        /** A–Z ignores a leading "The " / "A " the way libraries do. */
        fun sortName(name: String): String {
            val n = name.trim()
            for (p in listOf("the ", "a ", "an ")) if (n.length > p.length && n.regionMatches(0, p, 0, p.length, ignoreCase = true)) return n.substring(p.length)
            return n
        }
    }
}
