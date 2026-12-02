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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r31c group Q (items 7 and 8), the watch page under the player:
 *  a. Details, Find subtitles, Like and the three-dot More sit in one row, all as tall, one even 8 dp gap apart.
 *  b. Rate is now a Like icon (TalkBack reads "Like"), not the word "Rate".
 *  c. The extension · S1 E1 line and the title's name are inside Details, under the tabs (gone on other tabs).
 *  d. The Season dropdown: icon, 52 dp, the current season ticked in its menu.
 * Log tag YuR31cPlayer: R31CQ_RESULT_<case> PASS. Shots r31cq_*.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31cPlayerDeviceTest {
    @get:Rule val compose = createComposeRule()
    private fun log(s: String) = Log.i("YuR31cPlayer", s)
    private val density get() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    private val eps = (1..6).map { OnlineEpisode("yuq-s1e$it", "Lamp $it", 1, it, null, null, 24) } +
        (1..3).map { OnlineEpisode("yuq-s2e$it", "Wick $it", 2, it, null, null, 24) }
    private val detail = OnlineDetail(
        api = "YuQuill", url = "https://yu.test/q-show", name = "Yu Quill Road", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = "A quill maker walks the night road.",
        year = 2026, tags = listOf("Drama"), durationMin = 24, score = 8.1, contentRating = null, playData = null,
        episodes = mapOf("" to eps), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    @After fun tearDown() { OnlineSession.setStateForTest(null) }

    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun texts(s: String) = runCatching { compose.onAllNodesWithText(s, substring = false, useUnmergedTree = true).fetchSemanticsNodes() }.getOrDefault(emptyList())
    private fun bounds(tag: String): Rect? = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot }.getOrNull()
    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { compose.waitForIdle(); if (runCatching(ok).getOrDefault(false)) return true; SystemClock.sleep(100) }
        return runCatching(ok).getOrDefault(false)
    }
    private fun open() {
        OnlineSession.setStateForTest(OnlineSession.State(api = "YuQuill", detail = detail, version = "", episodes = eps, index = 0,
            phase = OnlineSession.Phase.PLAYING, linksDone = true))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineWatchPanel(player = null, onOpenItem = {}) } } }
        waitFor(8_000) { has("online_watch_panel") }
        canReach("tabs")
    }
    private fun click(tag: String) = compose.onNodeWithTag(tag, true).let { n ->
        if (Edition.isTv) n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else n.performClick()
    }
    private fun canReach(key: String) = runCatching { compose.onNodeWithTag("online_watch_panel", true).performScrollToKey(key); compose.waitForIdle(); true }.getOrDefault(false)

    @Test fun a_tabRowIsOneEvenRow() {
        open()
        FirstRun.shot("r31cq_a_row")
        val tags = listOf("online_watch_tab_details", "online_watch_subtitles", "online_watch_tab_rate", "online_watch_more")
        val b = tags.map { bounds(it) }
        log("R31CQ_A bounds=$b density=$density")
        assertTrue("all four controls are on the page · $b", b.all { it != null })
        val r = b.map { it!! }
        val tol = 2f * density
        assertTrue("one row (same centre line) · $r", r.all { kotlin.math.abs(it.center.y - r[0].center.y) < tol })
        assertTrue("all as tall (48 dp) · $r", r.all { kotlin.math.abs(it.height - 48f * density) < tol })
        val gaps = r.zipWithNext { x, y -> y.left - x.right }
        log("R31CQ_A gaps=${gaps.map { it / density }}dp")
        assertTrue("one even 8 dp gap, the More straight after Like · gaps=${gaps.map { it / density }}dp", gaps.all { kotlin.math.abs(it - 8f * density) < tol })
        log("R31CQ_RESULT_A PASS")
    }

    @Test fun b_rateIsALikeIcon() {
        open()
        val like = compose.onAllNodes(hasTestTag("online_watch_tab_rate") and hasContentDescription("Like"), false).fetchSemanticsNodes().size
        val rateWord = texts("Rate").size
        val b = bounds("online_watch_tab_rate")
        log("R31CQ_B like=$like rateWord=$rateWord bounds=$b")
        assertEquals("the tab is the Like icon (read as \"Like\")", 1, like)
        assertEquals("no \"Rate\" word in the row", 0, rateWord)
        assertTrue("round icon tab (square bounds) · $b", b != null && kotlin.math.abs(b.width - b.height) < 2f * density)
        click("online_watch_tab_rate")
        assertTrue("Like opens the rating picks inline", waitFor(5_000) { has("taste_fb_loved") })
        assertTrue("Like reads selected", waitFor(3_000) {
            compose.onAllNodesWithTag("online_watch_tab_rate", true).fetchSemanticsNodes().first().config.getOrElse(SemanticsProperties.Selected) { false }
        })
        FirstRun.shot("r31cq_b_like")
        log("R31CQ_RESULT_B PASS")
    }

    @Test fun c_titleSitsUnderDetails() {
        open()
        val tabs = bounds("online_watch_tabs")
        val name = texts("Yu Quill Road").firstOrNull()?.boundsInRoot
        val over = texts("YUQUILL · S1 E1").firstOrNull()?.boundsInRoot
        log("R31CQ_C tabs=$tabs name=$name over=$over")
        FirstRun.shot("r31cq_c_details")
        assertTrue("the title's name is on Details", name != null && over != null)
        assertTrue("name and extension · S/E line sit under the tabs · tabs=$tabs name=$name over=$over",
            tabs != null && name!!.top >= tabs.bottom - 1f && over!!.top >= tabs.bottom - 1f)
        click("online_watch_subtitles")
        assertTrue("subtitles open", waitFor(5_000) { has("online_subtitle_panel") })
        assertFalse("the title block belongs to Details, not every tab", texts("YUQUILL · S1 E1").isNotEmpty())
        log("R31CQ_RESULT_C PASS")
    }

    @Test fun d_seasonDropdownRedesign() {
        open()
        assertTrue("season dropdown", canReach("seasons") && has("online_watch_season"))
        val b = bounds("online_watch_season")
        log("R31CQ_D bounds=$b icon=${has("online_watch_season_icon")}")
        assertTrue("52 dp tall · $b", b != null && b.height >= 52f * density - 2f * density)
        assertTrue("a season icon leads it", has("online_watch_season_icon"))
        click("online_watch_season")
        assertTrue("menu opens", waitFor(5_000) { compose.onAllNodesWithTag("online_watch_season_option", true).fetchSemanticsNodes().size == 2 })
        assertEquals("the current season is ticked, only that one", 1, compose.onAllNodesWithTag("online_watch_season_tick", true).fetchSemanticsNodes().size)
        FirstRun.shot("r31cq_d_season_menu")
        log("R31CQ_RESULT_D PASS")
    }
}
