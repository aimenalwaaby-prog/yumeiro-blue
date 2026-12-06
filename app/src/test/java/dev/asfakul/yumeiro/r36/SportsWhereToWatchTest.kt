/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import dev.asfakul.yumeiro.sports.SportsScores
import dev.asfakul.yumeiro.ui.screens.stream.SportsMatchSheet
import dev.asfakul.yumeiro.ui.screens.stream.StreamLaunch
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 C1 (Form 1): Sports › Where to watch lists each country's broadcasters (ESPN geoBroadcasts and the match page),
 * every name opens Live TV on a channel search for it, and the share text carries the full list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SportsWhereToWatchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun geoBroadcastsAndTheMatchPageAreRead() {
        val e = JSONObject("""{"broadcasts":[{"type":"TV","name":"USA Net"}],
            "geoBroadcasts":[{"type":{"shortName":"TV"},"media":{"shortName":"Sky Sports"}},{"type":{"shortName":"Streaming"},"media":{"shortName":"Peacock"}},{"type":{"shortName":"TV"},"media":{"shortName":"usa net"}}]}""")
        assertEquals(listOf(SportsScores.Broadcast("USA Net", false), SportsScores.Broadcast("Sky Sports", false), SportsScores.Broadcast("Peacock", true)),
            SportsScores.broadcasts(e))
        val summary = """{"header":{"competitions":[{"broadcasts":[{"names":["NBC","Telemundo"]}]}]},
            "broadcasts":[{"type":{"shortName":"TV"},"media":{"shortName":"beIN SPORTS"}}]}"""
        val d = SportsScores.parseDetail(summary, "1", 0L)
        assertEquals(listOf("beIN SPORTS", "NBC", "Telemundo"), d.watch.map { it.name })
        assertEquals(listOf("USA Net", "beIN SPORTS"), SportsScores.merge(listOf(SportsScores.Broadcast("USA Net", false)), d.watch.take(1) + SportsScores.Broadcast("usa net", false)).map { it.name })
    }

    @Test fun aBroadcasterBecomesAChannelSearch() {
        assertEquals("ESPN", SportsScores.channelQuery("ESPN+"))
        assertEquals("Sky Sports", SportsScores.channelQuery("Sky Sports (UK)"))
        assertEquals("Peacock", SportsScores.channelQuery("Peacock App"))
        assertEquals("Apple TV", SportsScores.channelQuery("Apple TV"))
        StreamLaunch.watchOn("Sky Sports")
        assertTrue(StreamLaunch.takeSports())
        assertEquals("Sky Sports", StreamLaunch.takeQuery())
        assertNull("once", StreamLaunch.takeQuery())
        StreamLaunch.watchOn("ESPN"); StreamLaunch.watchSports()
        assertNull("the plain sports button searches nothing", StreamLaunch.takeQuery())
        StreamLaunch.takeSports()
    }

    @Test fun eachBroadcasterOpensLiveTv() {
        val m = SportsScores.Match("9", null, SportsScores.State.UPCOMING, "", "",
            listOf(SportsScores.Side("Arsenal", "ARS", null, null, false), SportsScores.Side("Chelsea", "CHE", null, null, false)), null, null,
            listOf(SportsScores.Broadcast("ESPN+", true), SportsScores.Broadcast("Sky Sports (UK)", false)))
        val asked = ArrayList<String?>()
        var closed = 0
        rule.setContent { MTPlayerTheme { SportsMatchSheet(m, "Football", { "" }, onDismiss = { closed++ }, onOpenLink = {}, onWatchOn = { asked += it }) } }
        rule.waitForIdle()
        rule.onAllNodesWithTag("sports_watch_item", true).assertCountEquals(2)
        rule.onAllNodesWithTag("sports_watch_item", true)[1].performClick()
        rule.onNodeWithTag("sports_watch_all", true).performClick()
        assertEquals(listOf("Sky Sports", null), asked)
        assertEquals(2, closed)
    }
}
