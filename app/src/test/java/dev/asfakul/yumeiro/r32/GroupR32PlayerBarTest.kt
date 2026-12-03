/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r32

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r32 items 20 + 21: the player's action bar (order, Download out of the menu, Like filled once rated). */
class GroupR32PlayerBarTest {
    private val ui = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/OnlinePlayerUi.kt").readText()

    @Test fun barOrderAndDownloadPlacement() {
        val bar = ui.substringAfter("WatchActionBar(").substringBefore("if (tab == WatchTab.SUBTITLES) item(")
        val order = listOf("online_watch_tab_details", "online_watch_subtitles", "online_watch_download", "online_watch_tab_rate", "online_watch_more")
        val at = order.map { bar.indexOf("\"$it\"") }
        assertTrue("every segment is in the bar: $at", at.all { it >= 0 })
        assertTrue("Details, Subtitles, Download, Like, More: $at", at.zipWithNext().all { (a, b) -> a < b })
        val menu = bar.substringAfter("WatchMoreMenu(")
        assertFalse("Download is no longer inside More", menu.contains("online_watch_download"))
        assertTrue("More fills its share", menu.contains("Modifier.weight(1f)"))
    }

    @Test fun likeFollowsTheRating() {
        assertTrue("the Like segment is active once a rating is set", ui.contains("active = liked != null"))
        assertTrue("the rating body reports a pick back", ui.contains("onChange = { liked = it }"))
        val fb = File("src/main/java/dev/asfakul/yumeiro/ui/screens/intel/TasteFeedback.kt").readText()
        assertTrue("TasteFeedbackBody calls onChange on a pick", fb.contains("onChange(next)"))
    }

    @Test fun otherPlayerRowsUseTheSameBar() {
        val ws = File("src/main/java/dev/asfakul/yumeiro/ui/screens/watch/WatchScreens.kt").readText()
        assertTrue("WatchActionsRow is the full-width bar", ws.substringAfter("fun WatchActionsRow(").substringBefore("\n\n").contains("WatchActionBar("))
    }
}
