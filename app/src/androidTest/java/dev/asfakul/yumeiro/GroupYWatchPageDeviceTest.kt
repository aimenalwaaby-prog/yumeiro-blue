/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.OnlineCast
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Group Y (B7): the page under the player shows what you need while watching (controls, sources, synopsis,
 * episodes) and no longer the title page's cast, About rows or trailers, even when the extension sends them.
 * Log tag YuGroupY: GY_RESULT_E PASS. Shot gy_e_watch.
 */
@RunWith(AndroidJUnit4::class)
class GroupYWatchPageDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val eps = (1..6).map { OnlineEpisode("yu-ep$it", "Chapter $it", 1, it, null, null, 24) }
    private val detail = OnlineDetail(
        api = "YuDemo", url = "https://yu.test/show", name = "Yu Lantern Road", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = "A lantern maker walks the night road.",
        year = 2026, tags = listOf("Drama"), durationMin = 24, score = 8.1, contentRating = null, playData = null,
        episodes = mapOf("" to eps), seasonNames = emptyMap(), recommendations = emptyList(),
        cast = listOf(OnlineCast("Yu Actor One", "Lead"), OnlineCast("Yu Actor Two", "Friend"), OnlineCast("Yu Actor Three")),
        trailers = listOf("https://www.youtube.com/watch?v=aaaaaaaaaaa"),
    )

    @After fun tearDown() { OnlineSession.setStateForTest(null) }

    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textShown(s: String) = runCatching { compose.onAllNodesWithText(s, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    @Test fun e_watchPageHasNoCastDetailsOrTrailers() {
        OnlineSession.setStateForTest(OnlineSession.State(api = "YuDemo", detail = detail, version = "", episodes = eps, index = 0, linksDone = true))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineWatchPanel(player = null, onOpenItem = {}) } } }
        val end = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < end && !has("online_watch_panel")) { compose.waitForIdle(); SystemClock.sleep(100) }
        // Give a late fetch time to land, so a section that appears after loading is caught too.
        SystemClock.sleep(2_500); compose.waitForIdle()
        FirstRun.shot("gy_e_watch")
        assertTrue("the panel is there", has("online_watch_panel"))
        assertTrue("synopsis stays", has("watch_description"))
        assertTrue("title stays", textShown("Yu Lantern Road"))
        val shown = listOf("online_watch_cast_list" to has("online_watch_cast"), "about" to has("online_watch_about"), "trailers" to has("online_watch_trailers"), "actor" to textShown("Yu Actor One"))
        Log.i("YuGroupY", "GY_E sections=$shown")
        // "online_watch_cast" is also the Chromecast action's tag; with no player that action is not offered.
        assertFalse("no cast list", has("online_watch_cast"))
        assertFalse("no About rows", has("online_watch_about"))
        assertFalse("no trailers", has("online_watch_trailers"))
        assertFalse("no actor names", textShown("Yu Actor One"))
        Log.i("YuGroupY", "GY_RESULT_E PASS")
    }

    /**
     * R28 item 2: no duplicate actions on the watch page. Next episode is on the control bar (not again as an
     * action), the source is chosen in the source box (no "Source 1/2" action), one "Find subtitles" entry, and
     * Download (also on the details page) sits under More. Log GY_RESULT_F PASS. Shot gy_f_actions.
     */
    @Test fun f_watchPageActionsAreNotDuplicated() {
        val links = listOf(
            dev.asfakul.yumeiro.online.OnlineLink("Yu Server A", "YuDemo", "https://yu.test/a.m3u8", null, 1080, true, false, emptyMap()),
            dev.asfakul.yumeiro.online.OnlineLink("Yu Server B", "YuDemo", "https://yu.test/b.m3u8", null, 720, true, false, emptyMap()),
        )
        OnlineSession.setStateForTest(OnlineSession.State(api = "YuDemo", detail = detail, version = "", episodes = eps, index = 0,
            phase = OnlineSession.Phase.PLAYING, links = links, linksDone = true))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineWatchPanel(player = null, onOpenItem = {}) } } }
        val end = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < end && !has("online_watch_panel")) { compose.waitForIdle(); SystemClock.sleep(100) }
        compose.waitForIdle()
        FirstRun.shot("gy_f_actions")
        val next = has("online_watch_next"); val src = has("online_watch_sources"); val subs = has("online_watch_subtitles")
        val more = has("online_watch_more"); val box = has("watch_server_box")
        val subLabel = textShown("Find subtitles")
        var download = false
        if (more) { compose.onNodeWithTag("online_watch_more", true).performClick(); compose.waitForIdle(); download = has("online_watch_download"); FirstRun.shot("gy_f_more") }
        android.util.Log.i("YuGroupY", "GY_CASE_F next=$next sources=$src subtitles=$subs label=$subLabel more=$more download=$download serverBox=$box")
        assertFalse("Next episode is on the control bar, not again as an action", next)
        assertFalse("the source box chooses the source; no Source x/y action", src)
        assertTrue("one subtitle finder, clearly named", subs && subLabel)
        assertTrue("the source box is still there", box)
        assertTrue("Download is under More", more && download)
        android.util.Log.i("YuGroupY", "GY_RESULT_F PASS")
    }

    private fun lines(): Int {
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("watch_title", true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(out) }
        return out.firstOrNull()?.lineCount ?: -1
    }

    /**
     * R28 item 29: a long stream title is one line with an ellipsis (the actions below never move); a tap shows the
     * whole title and a second tap folds it. Log GY_RESULT_G PASS. Shot gy_g_title.
     */
    @Test fun g_longStreamTitleIsOneLine() {
        val long = "Yu Lantern Road: The Night Market Where Every Lantern Remembers a Name and Every Name Remembers a Song (Director's Cut)"
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { dev.asfakul.yumeiro.ui.screens.watch.WatchTitle(long, overline = "Stream", meta = "2026 · 24 min") } } }
        compose.waitForIdle()
        val folded = lines()
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("watch_title", true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(out) }
        val overflow = out.firstOrNull()?.hasVisualOverflow == true
        FirstRun.shot("gy_g_title")
        compose.onNodeWithTag("watch_title", true).performClick(); compose.waitForIdle(); SystemClock.sleep(600); compose.waitForIdle()
        val open = lines()
        compose.onNodeWithTag("watch_title", true).performClick(); compose.waitForIdle(); SystemClock.sleep(600); compose.waitForIdle()
        val again = lines()
        Log.i("YuGroupY", "GY_G folded=$folded overflow=$overflow open=$open again=$again")
        assertTrue("folded title is one line (was $folded)", folded == 1)
        assertTrue("the long title is cut with an ellipsis", overflow)
        assertTrue("a tap shows the whole title (lines=$open)", open > 1)
        assertTrue("a second tap folds it (lines=$again)", again == 1)
        assertTrue("TalkBack still reads the whole title", textShown("(Director's Cut)"))
        Log.i("YuGroupY", "GY_RESULT_G PASS")
    }
}
