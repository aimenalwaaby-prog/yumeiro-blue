/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.search

import dev.asfakul.yumeiro.online.OnlineItem

/**
 * R28 item 42: facts some extensions report with a search result but CloudStream's SearchResponse has no room for
 * (Aniyomi / Mihon: status and genres). Kept by result (extension + url), at most [MAX], memory only; the filters read
 * them through [of]. Nothing here is invented: no entry means the extension didn't say.
 */
object SearchMeta {
    data class Meta(
        val status: SearchFilters.Status? = null,
        val genres: List<String> = emptyList(),
        val year: Int? = null,
        val episodes: Int? = null,
        val season: SearchFilters.Season? = null,
    ) {
        val empty get() = status == null && genres.isEmpty() && year == null && episodes == null && season == null
    }

    private const val MAX = 4000
    private val map = object : LinkedHashMap<String, Meta>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Meta>?) = size > MAX
    }

    fun put(api: String, url: String, m: Meta) { if (!m.empty) synchronized(map) { map["$api|$url"] = m } }
    fun of(i: OnlineItem): Meta? = synchronized(map) { map[i.key] }
    internal fun clearForTest() = synchronized(map) { map.clear() }

    /** Tachiyomi status numbers (SAnime / SManga share them) → a filter status. */
    fun statusOf(tachiyomi: Int): SearchFilters.Status? = when (tachiyomi) {
        1 -> SearchFilters.Status.AIRING
        2, 4 -> SearchFilters.Status.FINISHED
        5 -> SearchFilters.Status.CANCELLED
        6 -> SearchFilters.Status.HIATUS
        7 -> SearchFilters.Status.UPCOMING
        else -> null
    }

    /** "Action, Comedy" or "Action; Comedy" → names; empty for null. */
    fun genresOf(raw: String?): List<String> =
        raw.orEmpty().split(',', ';', '|').map { it.trim() }.filter { it.isNotEmpty() && it.length <= 40 }.distinct().take(20)
}
