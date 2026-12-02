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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel
import dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r31 §10 (group H), the page under the player:
 *  a. Dim, Autoplay, Auto-advance, Skip intros and Previous / Next are switches and items in the three-dot menu,
 *     not a bar on the page.
 *  b. Tabs under the player: Details (default), Find subtitles, Rate; "Now playing" stays on the playing episode.
 *  c. A Season dropdown, 12 episodes, then "Load more".
 * Log tag YuR31Player: R31PLY_RESULT_<case> PASS. Shots r31ply_*.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31PlayerDeviceTest {
    @get:Rule val compose = createComposeRule()
    private fun log(s: String) = Log.i("YuR31Player", s)

    private val s1 = (1..20).map { OnlineEpisode("yu-s1e$it", "Lantern $it", 1, it, null, null, 24) }
    private val s2 = (1..4).map { OnlineEpisode("yu-s2e$it", "Ember $it", 2, it, null, null, 24) }
    private val eps = s1 + s2
    private val detail = OnlineDetail(
        api = "YuPlayer", url = "https://yu.test/player-show", name = "Yu Player Road", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = "A lantern maker walks the night road.",
        year = 2026, tags = listOf("Drama"), durationMin = 24, score = 8.1, contentRating = null, playData = null,
        episodes = mapOf("" to eps), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    @After fun tearDown() { OnlineSession.setStateForTest(null) }

    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textShown(s: String) = runCatching { compose.onAllNodesWithText(s, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun selected(tag: String) = runCatching {
        compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().config.getOrElse(SemanticsProperties.Selected) { false }
    }.getOrDefault(false)
    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { compose.waitForIdle(); if (ok()) return true; SystemClock.sleep(100) }
        return ok()
    }
    private fun open(index: Int = 0) {
        OnlineSession.setStateForTest(OnlineSession.State(api = "YuPlayer", detail = detail, version = "", episodes = eps, index = index,
            phase = OnlineSession.Phase.PLAYING, linksDone = true))
        compose.setContent { FirstRun.AppBackground { Box(Modifier.fillMaxSize()) { OnlineWatchPanel(player = null, onOpenItem = {}) } } }
        waitFor(8_000) { has("online_watch_panel") }
    }
    /** TV emulators have no touch screen ("Failed to inject touch input"): click through semantics there, as the remote does. */
    private fun click(tag: String) = compose.onNodeWithTag(tag, true).let { n ->
        if (dev.asfakul.yumeiro.Edition.isTv) n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else n.performClick()
    }
    private fun canReach(key: String) = runCatching { compose.onNodeWithTag("online_watch_panel", true).performScrollToKey(key); true }.getOrDefault(false)

    @Test fun a_switchesAndStepsLiveInTheThreeDotMenu() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        WatchPrefs.init(ctx); WatchPrefs.setAutoPlay(ctx, false)
        open(index = 1)
        // TV opens the panel on the playing episode; the tab row sits above it.
        canReach("tabs")
        FirstRun.shot("r31ply_a_page")
        val bar = has("watch_control_bar"); val loose = has("watch_light")
        log("R31PLY_A bar=$bar looseSwitch=$loose more=${has("online_watch_more")}")
        assertFalse("no control bar on the page", bar || loose)
        assertTrue("three-dot More next to the tabs", has("online_watch_more"))
        click("online_watch_more")
        assertTrue("menu opens", waitFor(5_000) { has("watch_light") })
        FirstRun.shot("r31ply_a_menu")
        val items = listOf("watch_light", "watch_autoplay", "watch_autonext", "watch_autoskip", "watch_prev", "watch_next").associateWith { has(it) }
        log("R31PLY_A items=$items")
        assertTrue("Dim, Autoplay, Auto-advance, Skip intros, Previous, Next in the menu · $items", items.values.all { it })
        click("watch_autoplay")
        assertTrue("Autoplay switches on from the menu", waitFor(3_000) { WatchPrefs.autoPlay.value })
        assertTrue("switch reads on", waitFor(3_000) { selected("watch_autoplay") })
        click("watch_next")
        assertTrue("Next plays the next episode", waitFor(5_000) { OnlineSession.state.value?.index == 2 })
        WatchPrefs.setAutoPlay(ctx, false)
        log("R31PLY_RESULT_A PASS")
    }

    @Test fun b_tabsUnderThePlayer_detailsFirst() {
        open(index = 0)
        assertTrue("tab row", has("online_watch_tabs"))
        val tabs = listOf("online_watch_tab_details", "online_watch_subtitles", "online_watch_tab_rate").associateWith { has(it) }
        log("R31PLY_B tabs=$tabs detailsSelected=${selected("online_watch_tab_details")}")
        FirstRun.shot("r31ply_b_details")
        assertTrue("Details, Find subtitles, Rate · $tabs", tabs.values.all { it })
        assertTrue("Details is the default", selected("online_watch_tab_details"))
        assertTrue("sources under Details", has("watch_server_box"))
        assertTrue("Now playing stays", canReach("we_0") && textShown("Now playing"))
        canReach("tabs"); click("online_watch_subtitles")
        assertTrue("subtitle finder inline", waitFor(5_000) { has("online_subtitle_panel") })
        assertFalse("Details content hidden", has("watch_server_box"))
        FirstRun.shot("r31ply_b_subtitles")
        click("online_watch_tab_rate")
        assertTrue("rate picks inline", waitFor(5_000) { has("taste_fb_loved") })
        FirstRun.shot("r31ply_b_rate")
        log("R31PLY_RESULT_B PASS")
    }

    @Test fun c_seasonDropdown_twelveEpisodes_thenLoadMore() {
        open(index = 0)
        assertTrue("season dropdown", canReach("seasons") && has("online_watch_season"))
        assertEquals("one dropdown, not a chip per season", 1, compose.onAllNodesWithTag("online_watch_season", true).fetchSemanticsNodes().size)
        val twelfth = canReach("we_11"); val thirteenth = canReach("we_12")
        log("R31PLY_C twelfth=$twelfth thirteenth=$thirteenth")
        assertTrue("12 episodes listed", twelfth)
        assertFalse("not more than 12 at first", thirteenth)
        assertTrue("Load more", canReach("ep_more") && textShown("Load more"))
        FirstRun.shot("r31ply_c_window")
        compose.onNodeWithTag("online_watch_more_episodes", true).performClick()
        assertTrue("Load more lists the rest of the season", waitFor(5_000) { canReach("we_19") })
        assertFalse("season 1 has no more", has("online_watch_more_episodes"))
        canReach("seasons")
        compose.onNodeWithTag("online_watch_season", true).performClick()
        assertTrue("season menu", waitFor(5_000) { has("online_watch_season_option") })
        FirstRun.shot("r31ply_c_seasons")
        compose.onAllNodesWithTag("online_watch_season_option", true)[1].performClick()
        assertTrue("season 2 episodes", waitFor(5_000) { canReach("we_20") })
        log("R31PLY_RESULT_C PASS")
    }
}
