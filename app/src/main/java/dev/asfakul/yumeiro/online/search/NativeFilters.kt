/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.search

/**
 * R28 item 42, the native lane: Aniyomi and Mihon extensions publish their own filter list (sort, genres, status,
 * year, type) with names and values in plain words. Yumeiro's filters are matched to them BY NAME, so the site itself
 * filters, which finds titles the first page of a plain search never shows. Only filters that clearly match are
 * touched; everything else stays at the extension's default. Pure string matching → unit tested (NativeFiltersTest).
 *
 * [current] is what the search screen asks for right now; the providers read it while searching and the search cache
 * keys on [key], so a filtered answer is never served for an unfiltered search or the other way round.
 */
object NativeFilters {
    @Volatile var current: SearchFilters = SearchFilters()
    /** The manga search screen's choices (a separate screen; both can be open in the back stack). */
    @Volatile var manga: SearchFilters = SearchFilters()

    /** Part of the search cache key: empty when nothing would be set natively. */
    fun key(f: SearchFilters = current): String {
        val c = f.cleaned()
        val parts = buildList {
            if (c.sort != SearchFilters.Sort.BEST) add("s=${c.sort}")
            if (c.genres.isNotEmpty()) add("g=" + c.genres.sorted().joinToString(","))
            if (c.statuses.isNotEmpty()) add("st=" + c.statuses.map { it.name }.sorted().joinToString(","))
            if (c.yearFrom != null && c.yearFrom == c.yearTo) add("y=${c.yearFrom}")
            if (c.season != null) add("se=${c.season}")
            if (c.formats.isNotEmpty()) add("f=" + c.formats.map { it.name }.sorted().joinToString(","))
        }
        return parts.joinToString(";")
    }

    private fun norm(s: String) = s.lowercase().replace('_', ' ').replace('-', ' ').trim()
    private fun has(s: String, words: List<String>) = norm(s).let { n -> words.any { n.contains(it) } }

    private val SORT_WORDS = mapOf(
        SearchFilters.Sort.POPULAR to listOf("popular", "most viewed", "views", "popularity", "most watched"),
        SearchFilters.Sort.TOP_RATED to listOf("rating", "rated", "score", "top"),
        SearchFilters.Sort.NEWEST to listOf("latest", "newest", "recent", "release", "date added", "added", "updated", "new"),
        SearchFilters.Sort.OLDEST to listOf("oldest", "release", "date"),
        SearchFilters.Sort.TRENDING to listOf("trending", "hot"),
        SearchFilters.Sort.A_Z to listOf("a z", "a-z", "alphabet", "title", "name"),
        SearchFilters.Sort.Z_A to listOf("z a", "z-a", "alphabet", "title", "name"),
    )
    private val STATUS_WORDS = mapOf(
        SearchFilters.Status.AIRING to listOf("ongoing", "airing", "releasing", "currently", "on going"),
        SearchFilters.Status.FINISHED to listOf("completed", "finished", "ended", "complete"),
        SearchFilters.Status.UPCOMING to listOf("upcoming", "not yet", "coming soon", "not aired"),
        SearchFilters.Status.CANCELLED to listOf("cancel"),
        SearchFilters.Status.HIATUS to listOf("hiatus", "paused"),
    )
    private val FORMAT_WORDS = mapOf(
        SearchFilters.Format.TV to listOf("tv", "series"), SearchFilters.Format.MOVIE to listOf("movie", "film"),
        SearchFilters.Format.OVA to listOf("ova"), SearchFilters.Format.ONA to listOf("ona"),
        SearchFilters.Format.SPECIAL to listOf("special"), SearchFilters.Format.SHORT to listOf("short"),
        SearchFilters.Format.MUSIC to listOf("music"), SearchFilters.Format.DOCUMENTARY to listOf("documentary"),
    )
    private val SEASON_WORDS = mapOf(
        SearchFilters.Season.WINTER to "winter", SearchFilters.Season.SPRING to "spring",
        SearchFilters.Season.SUMMER to "summer", SearchFilters.Season.FALL to "fall",
    )

    /** A Sort filter: which value and direction, or null to leave it. */
    fun pickSort(values: List<String>, f: SearchFilters): Pair<Int, Boolean>? {
        val words = SORT_WORDS[f.sort] ?: return null
        // Exact-ish first ("Popular" over "Popular this week"), then contains.
        val i = values.indexOfFirst { norm(it) in words }.takeIf { it >= 0 } ?: values.indexOfFirst { has(it, words) }.takeIf { it >= 0 } ?: return null
        val asc = f.sort == SearchFilters.Sort.A_Z || f.sort == SearchFilters.Sort.OLDEST
        return i to asc
    }

    /** A Select filter called [name] with [values]: the value index to choose, or null to leave it. */
    fun pickSelect(name: String, values: List<String>, f: SearchFilters): Int? {
        val n = norm(name)
        fun first(pred: (String) -> Boolean) = values.indexOfFirst(pred).takeIf { it >= 0 }
        return when {
            ("sort" in n || "order" in n) -> pickSort(values, f)?.first?.takeIf { f.sort != SearchFilters.Sort.BEST }
            "status" in n -> f.statuses.singleOrNull()?.let { s -> first { has(it, STATUS_WORDS.getValue(s)) } }
            "season" in n -> f.season?.let { s -> first { norm(it).startsWith(SEASON_WORDS.getValue(s)) || norm(it) == SEASON_WORDS.getValue(s) } }
            "year" in n -> f.yearFrom?.takeIf { it == f.yearTo }?.let { y -> first { norm(it) == y.toString() } }
            "type" in n || "format" in n -> f.formats.singleOrNull()?.let { fm -> first { v -> FORMAT_WORDS.getValue(fm).any { norm(v) == it } } }
            "genre" in n || "category" in n -> f.genres.singleOrNull()?.let { g -> first { SearchFilters.genreMatches(g, it) } }
            else -> null
        }
    }

    /** A check box / tri-state inside group [group]: true = tick / include, null = leave it. */
    fun pickCheck(group: String, item: String, f: SearchFilters): Boolean? {
        val g = norm(group)
        return when {
            "genre" in g || "category" in g || "tag" in g -> if (f.genres.any { SearchFilters.genreMatches(it, item) }) true else null
            "status" in g -> if (f.statuses.any { s -> has(item, STATUS_WORDS.getValue(s)) }) true else null
            "type" in g || "format" in g -> if (f.formats.any { fm -> FORMAT_WORDS.getValue(fm).any { norm(item) == it } }) true else null
            "season" in g -> f.season?.let { s -> if (norm(item).startsWith(SEASON_WORDS.getValue(s))) true else null }
            "year" in g -> f.yearFrom?.takeIf { it == f.yearTo }?.let { y -> if (norm(item) == y.toString()) true else null }
            else -> null
        }
    }

    /** Aniyomi: sets [list] in place; returns how many filters were set. */
    fun applyAnime(list: List<eu.kanade.tachiyomi.animesource.model.AnimeFilter<*>>, f: SearchFilters = current): Int {
        val c = f.cleaned(); var n = 0
        if (!c.active) return 0
        for (x in list) n += runCatching { applyAnimeOne(x, c, "") }.getOrDefault(0)
        return n
    }

    private fun applyAnimeOne(x: eu.kanade.tachiyomi.animesource.model.AnimeFilter<*>, f: SearchFilters, group: String): Int {
        when (x) {
            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Sort -> {
                if (f.sort == SearchFilters.Sort.BEST) return 0
                val (i, asc) = pickSort(x.values.toList(), f) ?: return 0
                x.state = eu.kanade.tachiyomi.animesource.model.AnimeFilter.Sort.Selection(i, asc); return 1
            }
            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Select<*> -> {
                val i = pickSelect(x.name, x.values.map { it.toString() }, f) ?: return 0
                x.state = i; return 1
            }
            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.CheckBox -> { if (pickCheck(group, x.name, f) == true) { x.state = true; return 1 }; return 0 }
            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.TriState -> {
                if (pickCheck(group, x.name, f) == true) { x.state = eu.kanade.tachiyomi.animesource.model.AnimeFilter.TriState.STATE_INCLUDE; return 1 }; return 0
            }
            is eu.kanade.tachiyomi.animesource.model.AnimeFilter.Group<*> ->
                return x.state.sumOf { (it as? eu.kanade.tachiyomi.animesource.model.AnimeFilter<*>)?.let { c -> applyAnimeOne(c, f, x.name) } ?: 0 }
            else -> return 0
        }
    }

    /** Mihon (manga): the same matching for its filter classes. */
    fun applyManga(list: List<eu.kanade.tachiyomi.source.model.Filter<*>>, f: SearchFilters = manga): Int {
        val c = f.cleaned(); var n = 0
        if (!c.active) return 0
        for (x in list) n += runCatching { applyMangaOne(x, c, "") }.getOrDefault(0)
        return n
    }

    private fun applyMangaOne(x: eu.kanade.tachiyomi.source.model.Filter<*>, f: SearchFilters, group: String): Int {
        when (x) {
            is eu.kanade.tachiyomi.source.model.Filter.Sort -> {
                if (f.sort == SearchFilters.Sort.BEST) return 0
                val (i, asc) = pickSort(x.values.toList(), f) ?: return 0
                x.state = eu.kanade.tachiyomi.source.model.Filter.Sort.Selection(i, asc); return 1
            }
            is eu.kanade.tachiyomi.source.model.Filter.Select<*> -> {
                val i = pickSelect(x.name, x.values.map { it.toString() }, f) ?: return 0
                x.state = i; return 1
            }
            is eu.kanade.tachiyomi.source.model.Filter.CheckBox -> { if (pickCheck(group, x.name, f) == true) { x.state = true; return 1 }; return 0 }
            is eu.kanade.tachiyomi.source.model.Filter.TriState -> {
                if (pickCheck(group, x.name, f) == true) { x.state = eu.kanade.tachiyomi.source.model.Filter.TriState.STATE_INCLUDE; return 1 }; return 0
            }
            is eu.kanade.tachiyomi.source.model.Filter.Group<*> ->
                return x.state.sumOf { (it as? eu.kanade.tachiyomi.source.model.Filter<*>)?.let { c -> applyMangaOne(c, f, x.name) } ?: 0 }
            else -> return 0
        }
    }
}
