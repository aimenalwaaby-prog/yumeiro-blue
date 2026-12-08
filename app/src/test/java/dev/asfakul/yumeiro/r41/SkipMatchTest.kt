/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import dev.asfakul.yumeiro.online.anime.SkipMatch
import dev.asfakul.yumeiro.tracking.v2.TrackMatch.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * r41 item 54: AniSkip times are asked for the right entry and episode. Fixtures are AniList's answers for
 * "Solo Leveling" and "Demon Slayer" as read on 2026-12-08 (ids, MAL ids, formats, episode counts, relations).
 * Old code: the first search hit (any season, the movie) and the source's episode number as is.
 */
class SkipMatchTest {
    private val soloS1 = Candidate(151807, 52299, listOf("Ore dake Level Up na Ken", "Solo Leveling"), 2024, "TV", 12)
    private val soloMovie = Candidate(184694, 59841, listOf("Ore dake Level Up na Ken: ReAwakening", "Solo Leveling -ReAwakening-"), 2024, "MOVIE", 1)
    private val soloS2 = Candidate(176496, 58567, listOf("Ore dake Level Up na Ken: Season 2 - Arise from the Shadow", "Solo Leveling Season 2 -Arise from the Shadow-"), 2025, "TV", 13)
    private val solo = listOf(soloMovie, soloS2, soloS1) // the movie first, as a search may answer

    private val nodes = mapOf(
        151807 to SkipMatch.Node(151807, 52299, 12, "TV", null, 176496),
        176496 to SkipMatch.Node(176496, 58567, 13, "TV", 151807, null),
        101922 to SkipMatch.Node(101922, 38000, 26, "TV", null, 129874),
        129874 to SkipMatch.Node(129874, 49926, 7, "TV", 101922, 142329),
        142329 to SkipMatch.Node(142329, 47778, 11, "TV", 129874, 145139),
        145139 to SkipMatch.Node(145139, 51019, 11, "TV", 142329, null),
    )

    @Test fun seasonAndBase() {
        assertEquals(2, SkipMatch.seasonIn("Solo Leveling Season 2 -Arise from the Shadow-"))
        assertEquals(2, SkipMatch.seasonIn("Re:Zero 2nd Season"))
        assertEquals(3, SkipMatch.seasonIn("Attack on Titan S3"))
        assertEquals(2, SkipMatch.seasonIn("Mushoku Tensei Second Season"))
        assertNull(SkipMatch.seasonIn("Solo Leveling"))
        assertNull(SkipMatch.seasonIn("86 Eighty Six"))
        assertEquals("Solo Leveling", SkipMatch.base("Solo Leveling Season 2 -Arise from the Shadow- (Dub)"))
        assertEquals("Demon Slayer", SkipMatch.base("Demon Slayer: Kimetsu no Yaiba"))
    }

    @Test fun picksTheSeasonNotTheMovie() {
        assertEquals(151807, SkipMatch.pick("Solo Leveling", null, 2024, false, solo)?.aniListId)
        assertEquals("the episode's season", 176496, SkipMatch.pick("Solo Leveling", 2, null, false, solo)?.aniListId)
        assertEquals("season in the title", 176496, SkipMatch.pick("Solo Leveling Season 2 (Sub)", null, null, false, solo)?.aniListId)
        assertEquals("a film source gets the film", 184694, SkipMatch.pick("Solo Leveling ReAwakening", null, 2024, true, solo)?.aniListId)
        assertNull("nothing close", SkipMatch.pick("Frieren", null, null, false, solo))
    }

    @Test fun placesStraightThroughNumbers() {
        val get = { id: Int -> nodes[id] }
        fun at(start: Int, n: Int) = SkipMatch.place(nodes.getValue(start), n, get).let { it.first.malId to it.second }
        assertEquals("inside season 1", 52299 to 5, at(151807, 5))
        assertEquals("season 1 entry, episode 13 = season 2 episode 1", 58567 to 1, at(151807, 13))
        assertEquals("season 2 listed as 13-25", 58567 to 4, at(176496, 16))
        assertEquals("Demon Slayer 26 + 7: episode 40 is Entertainment District episode 7", 47778 to 7, at(101922, 40))
        assertEquals("past the last known entry: left as is", 58567 to 30, at(176496, 30))
    }
}
