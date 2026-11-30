/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import java.util.Locale

/**
 * R28 item 18: search and filters for browsing repositories and the providers inside them, in one pure place (the
 * screens only hold the query and the chosen chips). Provider type is detected from the manifest by
 * [dev.asfakul.yumeiro.sources.ecosystem.RepoFormats] when a repository is added; here it is only a label to filter by.
 */
object RepoBrowse {
    /** One repository row, whatever ecosystem it is from. */
    data class Row(
        val url: String, val name: String, val type: String, val origin: String = "user",
        val description: String? = null, val github: String? = null, val count: Int = 0, val stars: Int = 0,
    )

    /** One provider (plugin) row inside a repository. */
    data class Provider(val id: String, val name: String, val type: String, val categories: List<String>, val repoName: String, val lang: String? = null)

    private fun norm(s: String?) = s.orEmpty().lowercase(Locale.ROOT)

    /** Every word of [query] must appear in one of the fields (name, link, GitHub, description, type). */
    private fun matches(query: String, vararg fields: String?): Boolean {
        val words = norm(query).split(' ', '\t').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val hay = fields.joinToString(" ") { norm(it) }
        return words.all { it in hay }
    }

    fun repos(all: List<Row>, query: String = "", type: String? = null, origin: String? = null): List<Row> =
        all.asSequence()
            .filter { type == null || it.type.equals(type, true) }
            .filter { origin == null || it.origin == origin }
            .filter { matches(query, it.name, it.url, it.github, it.description, it.type) }
            .toList()

    fun providers(all: List<Provider>, query: String = "", type: String? = null, category: String? = null): List<Provider> =
        all.asSequence()
            .filter { type == null || it.type.equals(type, true) }
            .filter { category == null || it.categories.any { c -> c.equals(category, true) } }
            .filter { matches(query, it.name, it.repoName, it.type, it.lang, it.categories.joinToString(" ")) }
            .toList()

    /** The types present, most common first (chips only when there are two or more). */
    fun types(rows: List<String>): List<String> = rows.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    /** Provider categories from the manifest's raw type words ("anime", "TvSeries", "movies"…), in plain names. */
    fun categoryOf(raw: String): String = when (norm(raw).replace("_", "").replace(" ", "")) {
        "anime", "animemovie", "ova" -> "Anime"
        "movie", "movies", "film" -> "Movies"
        "tvseries", "tv", "series", "show", "shows" -> "Series"
        "asiandrama", "drama", "kdrama" -> "Drama"
        "cartoon" -> "Cartoon"
        "documentary" -> "Documentary"
        "live", "livestream", "tvchannel" -> "Live"
        "manga", "comic", "manhwa" -> "Manga"
        "novel", "lightnovel" -> "Novel"
        "" -> "Other"
        else -> "Other"
    }
}
