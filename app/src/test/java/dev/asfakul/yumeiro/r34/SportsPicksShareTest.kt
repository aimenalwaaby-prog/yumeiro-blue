/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.sports.SportsPicks
import dev.asfakul.yumeiro.sports.SportsScores
import dev.asfakul.yumeiro.sports.SportsScores.Sport
import dev.asfakul.yumeiro.sports.SportsShare
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** r34 items 24 + 25: Sports picks several sports/days; a shared match says where to watch it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SportsPicksShareTest {
    private val day = LocalDate.of(2026, 12, 5)
    private fun match(id: String, watch: List<SportsScores.Broadcast> = emptyList()) = SportsScores.Match(
        id, null, SportsScores.State.UPCOMING, "", "",
        listOf(SportsScores.Side("Arsenal", "ARS", null, null, false), SportsScores.Side("Chelsea", "CHE", null, null, false)),
        "https://www.espn.com/soccer/match/_/gameId/$id", watch = watch,
    )

    @Test fun togglesKeepAtLeastOneAndPairsFollowOrder() {
        val two = SportsPicks.toggle(setOf(Sport.FOOTBALL), Sport.CRICKET)
        assertEquals(setOf(Sport.FOOTBALL, Sport.CRICKET), two)
        assertEquals(setOf(Sport.FOOTBALL), SportsPicks.toggle(setOf(Sport.FOOTBALL), Sport.FOOTBALL))
        assertEquals(listOf(Sport.FOOTBALL to 0, Sport.CRICKET to 0, Sport.FOOTBALL to 1, Sport.CRICKET to 1), SportsPicks.pairs(two, setOf(1, 0)))
        assertEquals(two, SportsPicks.sportsOf(SportsPicks.encode(two.map { it.id })))
        assertEquals(setOf(-1, 2), SportsPicks.daysOf("2,-1,99,x"))
    }

    @Test fun sectionsNameSportAndDayOnlyWhenSeveralArePicked() {
        val a = SportsScores.Board(Sport.FOOTBALL, day, listOf(SportsScores.League("Premier League", listOf(match("1")))), SportsScores.Source.ESPN, 1L)
        val b = SportsScores.Board(Sport.CRICKET, day, listOf(SportsScores.League("IPL", listOf(match("2")))), SportsScores.Source.ESPN, 2L)
        val one = SportsPicks.sections(listOf(a), false, false, { it.id }, { "Today" })
        assertEquals(listOf("Premier League"), one.map { it.title })
        val both = SportsPicks.sections(listOf(a, b), true, true, { it.id }, { "Today" })
        assertEquals(listOf("Today · football · Premier League", "Today · cricket · IPL"), both.map { it.title })
        assertEquals(1L, SportsPicks.status(listOf(a, b))!!.fetchedAt)
    }

    @Test fun espnBroadcastsAreReadAndShared() {
        val e = JSONObject("""{"broadcasts":[{"type":"TV","name":"ESPN Deportes"},{"type":"STREAMING","name":"ESPN+"},{"type":"TV","name":"espn deportes"}],"broadcast":"x"}""")
        val w = SportsScores.broadcasts(e)
        assertEquals(listOf(SportsScores.Broadcast("ESPN Deportes", false), SportsScores.Broadcast("ESPN+", true)), w)
        assertEquals(listOf("Paramount+"), SportsScores.broadcasts(JSONObject("""{"broadcast":"Paramount+"}""")).map { it.name })
        val text = SportsShare.text(match("9", w), "Premier League", "Football", "Sat 5 Dec, 20:00", SportsShare.Labels("Where to watch", "TV", "Streaming"))
        assertTrue(text, text.contains("Arsenal vs Chelsea"))
        assertTrue(text, text.contains("Football · Premier League · Sat 5 Dec, 20:00"))
        assertTrue(text, text.contains("Where to watch: ESPN Deportes (TV), ESPN+ (Streaming)"))
        assertTrue(text, text.endsWith("https://www.espn.com/soccer/match/_/gameId/9"))
    }
}
