/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.meta

/**
 * r42: the copy of a TMDB picture that suits the slot it is drawn in. Answers name one size (a phone-sized `w500`
 * poster, a `w780` backdrop); a banner across a 1080 px phone or a 4K television stretched that copy and looked soft.
 * Each size is a file TMDB serves as it is, so nothing is re-encoded. Other hosts (AniList) name their largest
 * copy already and are kept. Pure; unit tested.
 */
object ArtSize {
    private val TMDB = Regex("""^(https://image\.tmdb\.org/t/p/)(w\d+|original)(/.+)$""")
    private val BACKDROPS = listOf(300, 780, 1280)
    private val POSTERS = listOf(92, 154, 185, 342, 500, 780)

    /** [url] at the smallest backdrop size at least [px] wide (the original past 1280), never below the size named. */
    fun backdrop(url: String?, px: Int): String? = sized(url, px, BACKDROPS)

    /** [url] at the smallest poster size at least [px] wide (the original past 780), never below the size named. */
    fun poster(url: String?, px: Int): String? = sized(url, px, POSTERS)

    /** A small copy to show while the slot's copy loads (`w300` backdrop, `w92` poster); null when it would not be smaller. */
    fun preview(url: String?, poster: Boolean): String? {
        val m = url?.let { TMDB.matchEntire(it) } ?: return null
        val want = if (poster) 92 else 300
        val named = width(m.groupValues[2])
        return if (named <= want) null else m.groupValues[1] + "w$want" + m.groupValues[3]
    }

    private fun width(seg: String): Int = if (seg == "original") Int.MAX_VALUE else seg.drop(1).toIntOrNull() ?: Int.MAX_VALUE

    private fun sized(url: String?, px: Int, ladder: List<Int>): String? {
        if (url == null) return null
        val m = TMDB.matchEntire(url) ?: return url
        val named = width(m.groupValues[2])
        val pick = ladder.firstOrNull { it >= px }
        val seg = when {
            pick == null -> "original"
            pick <= named -> return url
            else -> "w$pick"
        }
        return m.groupValues[1] + seg + m.groupValues[3]
    }
}
