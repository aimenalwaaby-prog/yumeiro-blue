/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.test.performScrollToKey
import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.screens.TabPagerProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R16 Step 3, group 1 (Home and navigation) on an emulator, through the real UI:
 * H1 Home shows its list, H4 every bottom tab opens its page and back returns Home,
 * H10 the top-bar search suggests a recent search, H7 a VIEW intent for a web video opens the player, H8 the open tab survives the activity
 * being recreated, H13 the inbox opens from the top bar and back closes it, H12 the
 * "Continue" widget is offered to the launcher.
 */
@RunWith(AndroidJUnit4::class)
class HomeNavigationDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun log(s: String) = Log.i("YuHomeNavTest", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(FirstRun.navTag(rule, tag), true).fetchSemanticsNodes().isNotEmpty()
    private fun waitTag(tag: String, ms: Long = 30_000) {
        val ok = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
        assertTrue("no '$tag' after ${ms}ms · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun waitGone(tag: String, ms: Long = 10_000) {
        val ok = runCatching { rule.waitUntil(ms) { !has(tag) }; true }.getOrDefault(false)
        assertTrue("'$tag' still shown after ${ms}ms", ok)
    }
    private fun waitPage(p: Int, ms: Long = 8_000) {
        val ok = runCatching { rule.waitUntil(ms) { TabPagerProbe.page == p }; true }.getOrDefault(false)
        assertTrue("tab page ${TabPagerProbe.page}, wanted $p · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    private fun back() { closeGuide(); FirstRun.shell("input keyevent 4") }
    /** The "Keep notifications on time" guide opens by itself 8 s after start (ReminderHost);
     *  a back would close it instead of acting on the page under test. */
    private fun closeGuide() {
        FirstRun.dismissForeignDialog(rule)
        if (has("reliability_guide")) { log("closing the reliability guide first"); runCatching { tap("guide_close") }; waitGone("reliability_guide", 5_000) }
    }
    private fun focusedTags(): List<String> = runCatching {
        rule.onAllNodes(androidx.compose.ui.test.isFocused(), true).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    }.getOrDefault(emptyList())

    @Before fun setUp() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        runCatching { ui.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        FirstRun.toTabs(rule)
    }

    @Test fun h1_h4_everyTabOpensAndBackReturnsHome() {
        waitTag("home_screen_root")
        val tabs = listOf("nav_tab_yumix", "nav_tab_music", "nav_tab_yumix", "nav_tab_library")
        tabs.forEach { waitTag(it) }
        for ((i, t) in tabs.withIndex().drop(1)) {
            tap(t); waitPage(i); log("tab $t → page $i")
        }
        back(); waitPage(0)
        waitTag("home_screen_root")
    }

    @Test fun h2_continueVideoCardOpensVideosWhenEmpty() {
        // Nothing watched: the card says "Open videos" and goes to the Videos tab. In the full
        // suite earlier classes leave a watched video (43697438813), and then the same button is
        // "Resume" and opens the player. Both are right; check the one that applies.
        // TV (43768054941, 540 dp tall): the Continue row is below the setup card and Spaces, so
        // the lazy list has not composed it yet. Scroll to it, as a user does.
        closeGuide()
        if (!has("home_continue_video")) runCatching {
            rule.onNodeWithTag("home_list", true).performScrollToKey("continue_row"); rule.waitForIdle()
        }
        waitTag("home_continue_video")
        val resume = rule.onAllNodesWithTag("home_continue_video_play", true).fetchSemanticsNodes()
            .any { n -> n.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty().contains("Resume") }
        log("continue video card: resume=$resume")
        tap("home_continue_video_play")
        // Resume of an online title opens its detail page ("Continue S1E1"), by design
        // (MTPlayerApp: openOnline); device and YouTube videos open the player. Run 43724760853:
        // the drama test watched last, so the card held a drama.
        if (resume) {
            val until = android.os.SystemClock.uptimeMillis() + 30_000
            while (android.os.SystemClock.uptimeMillis() < until && !has("video_player_root") && !has("online_detail_screen")) Thread.sleep(300)
        }
        if (resume && has("online_detail_screen")) {
            log("continue video (online title) → its detail page")
            back(); waitGone("online_detail_screen", 15_000)
        } else if (resume) {
            waitTag("video_player_root", 30_000)
            log("continue video (watched) → player")
            // Same exit as h7: back (twice at most: the first may only hide the controls) leaves
            // the floating window, then close it.
            var presses = 0
            while (presses < 3 && !has("video_floating_player")) { back(); presses++; Thread.sleep(1_200) }
            waitTag("video_floating_player", 10_000)
            tap("floating_close"); waitGone("video_player_root", 15_000)
        } else {
            waitPage(2, 15_000)
            log("continue video (empty) → page ${TabPagerProbe.page}")
            back(); waitPage(0, 15_000)
        }
    }

    @Test fun h3_navBarShortcutOpensItsPage() {
        val inst = InstrumentationRegistry.getInstrumentation()
        try {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.navigation.NavPrefs.setShortcut(ctx, dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.INBOX, true) }
            waitTag("nav_shortcut_inbox", 15_000)
            tap("nav_shortcut_inbox")
            waitTag("inbox_screen")
            back(); waitGone("inbox_screen")
        } finally {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.navigation.NavPrefs.setShortcut(ctx, dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.INBOX, false) }
        }
    }

    @Test fun h5_tvLayoutShowsTheRailAndDpadMovesTabs() {
        val inst = InstrumentationRegistry.getInstrumentation()
        try {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.tv.TvMode.set(ctx, dev.asfakul.yumeiro.ui.tv.TvMode.Pref.TV) }
            waitTag("tv_nav_rail", 15_000)
            waitTag("tv_nav_tab_music")
            // 44198639260 (TV api34): focus is on the rail's Home item from start-up (not touch mode).
            // A semantics tap there selected Music without moving focus, a state a remote can't make
            // (Right then re-selected Home). With focus on the rail, choose Music the remote way:
            // Down until Music has focus, then centre. On a touch emulator (api24) the tap stays.
            if (focusedTags().any { it.startsWith("tv_nav_") }) {
                var downs = 0
                while (downs < 6 && "tv_nav_tab_music" !in focusedTags()) {
                    FirstRun.shell("input keyevent KEYCODE_DPAD_DOWN"); Thread.sleep(500); rule.waitForIdle(); downs++
                }
                log("h5: remote path, $downs DOWN, focused=${focusedTags()}")
                assertTrue("D-pad Down never reached the Music rail item; focus ${focusedTags()}", "tv_nav_tab_music" in focusedTags())
                FirstRun.shell("input keyevent KEYCODE_DPAD_CENTER"); Thread.sleep(500); rule.waitForIdle()
            } else {
                tap("tv_nav_tab_music")
            }
            // 43765162241 (TV api24): the tap left the pager on page 0 and the app logged nothing.
            // Keep the failure, but record what the rail and the pager looked like.
            if (runCatching { rule.waitUntil(15_000) { TabPagerProbe.page == 1 }; true }.getOrDefault(false).not()) {
                FirstRun.shot("h5_rail_tap_no_page")
                val sel = rule.onAllNodesWithTag("tv_nav_tab_music", true).fetchSemanticsNodes()
                    .map { it.config.getOrElseNullable(SemanticsProperties.Selected) { null } }
                log("h5: tap on tv_nav_tab_music left page ${TabPagerProbe.page} · music selected=$sel focused=${focusedTags()}")
            }
            waitPage(1, 1_000)
            // After a tab change the TV layout puts focus into the page (43693532355: focus on
            // ytmusic_chip_explore), so do what a remote user does: LEFT to the rail (the first key
            // may only leave touch mode, so up to four), then DOWN to the next tab, then centre.
            var onRail = false
            // TV api34 44192958569 / 44195239132: the rail was entered on Home, not Music. Name the key
            // that did it, the touch mode and which rail tab reads as selected.
            fun railState(): String {
                var touch: Boolean? = null
                rule.runOnUiThread { touch = rule.activity.window.decorView.isInTouchMode }
                val selected = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("tv tab") { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("tv_nav_tab_") == true }, true).fetchSemanticsNodes()
                    .filter { it.config.getOrElseNullable(SemanticsProperties.Selected) { null } == true }
                    .map { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } }
                return "touch=$touch selected=$selected focused=${focusedTags()} page=${TabPagerProbe.page}"
            }
            log("tv rail: before LEFT ${railState()}")
            // If focus is still on the rail after choosing Music, go Right into the page first, as a
            // remote user does; Left back to the rail is what this test checks (X9-4).
            if (focusedTags().any { it.startsWith("tv_nav_") }) {
                FirstRun.shell("input keyevent KEYCODE_DPAD_RIGHT"); Thread.sleep(500); rule.waitForIdle()
                log("tv rail: focus started on the rail; after RIGHT ${railState()}")
                assertEquals("D-pad Right into the page must not change the tab", 1, TabPagerProbe.page)
            }
            for (i in 0 until 4) {
                FirstRun.shell("input keyevent KEYCODE_DPAD_LEFT"); Thread.sleep(500); rule.waitForIdle()
                log("tv rail: LEFT #${i + 1} ${railState()}")
                if (focusedTags().any { it.startsWith("tv_nav_") }) { onRail = true; break }
            }
            // X9-4: before the fix focus stayed on the pinned off-screen Home card and LEFT went nowhere.
            log("tv rail: after LEFT focused=${focusedTags()} onRail=$onRail")
            assertTrue("D-pad LEFT never reached the rail; focus ${focusedTags()}", onRail)
            // Entering the rail lands on the selected tab (Music), not on its first item.
            assertTrue("rail entered on ${focusedTags()}, not on the selected tab", "tv_nav_tab_music" in focusedTags())
            assertEquals("D-pad Left must open the rail, not change the tab", 1, TabPagerProbe.page)
            FirstRun.shell("input keyevent KEYCODE_DPAD_DOWN"); Thread.sleep(600); rule.waitForIdle()
            log("tv rail: after DOWN focused=${focusedTags()}")
            FirstRun.shell("input keyevent KEYCODE_DPAD_CENTER")
            val moved = runCatching { rule.waitUntil(10_000) { TabPagerProbe.page != 1 }; true }.getOrDefault(false)
            log("tv rail: dpad down + centre from page 1 → page ${TabPagerProbe.page} moved=$moved")
            assertTrue("D-pad down + centre on the rail did not change tab (page ${TabPagerProbe.page}) · ${FirstRun.onScreen(rule)}", moved)
        } finally {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.tv.TvMode.set(ctx, dev.asfakul.yumeiro.ui.tv.TvMode.Pref.AUTO) }
        }
    }

    @Test fun h7_viewIntentForAWebVideoOpensThePlayer() {
        val url = "https://archive.org/download/f20110625mad/f20110625mad.mp4"
        val out = FirstRun.shell("am start -W -a android.intent.action.VIEW -d $url -t video/mp4 -n ${ctx.packageName}/dev.asfakul.yumeiro.MainActivity")
        log("am start: ${out.trim().take(200)}")
        waitTag("video_player_root", 60_000)
        // A key back first hides the controls (TV rule, VideoPlayerModal), the next one leaves
        // the full player; the default back action keeps the video in the floating window.
        var presses = 0
        while (presses < 3 && !has("video_floating_player")) { back(); presses++; Thread.sleep(1_200) }
        log("left the full player after $presses back presses; floating=${has("video_floating_player")}")
        waitTag("video_floating_player", 10_000)
        tap("floating_close"); waitGone("video_player_root", 15_000)
    }

    @Test fun h7b_sharedTextWithAVideoLinkOpensThePlayer() {
        // Share sheet → Yumeiro with text around the link (IncomingMedia.extractUrl).
        val url = "https://archive.org/download/f20110625mad/f20110625mad.mp4"
        val out = FirstRun.shell("am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Watch_this:_$url' -n ${ctx.packageName}/dev.asfakul.yumeiro.MainActivity")
        log("am start SEND: ${out.trim().take(200)}")
        waitTag("video_player_root", 60_000)
        var presses = 0
        while (presses < 3 && !has("video_floating_player")) { back(); presses++; Thread.sleep(1_200) }
        waitTag("video_floating_player", 10_000)
        tap("floating_close"); waitGone("video_player_root", 15_000)
    }

    @Test fun h8_openTabSurvivesRecreate() {
        tap("nav_tab_library"); waitPage(3)
        rule.activityRule.scenario.recreate()
        FirstRun.toTabs(rule)
        waitPage(3, 15_000)
        log("after recreate page=${TabPagerProbe.page}")
    }

    @Test fun h13_inboxOpensFromTheTopBarAndBackCloses() {
        waitTag("topbar_inbox_action")
        tap("topbar_inbox_action")
        waitTag("inbox_screen")
        back(); waitGone("inbox_screen")
        assertEquals(0, TabPagerProbe.page)
    }

    @Test fun h10_topBarSearchSuggestsARecentSearch() {
        dev.asfakul.yumeiro.ui.components.RecentSearches.add(ctx, "library", "yumeiro nightfall")
        waitTag("topbar_search_action")
        tap("topbar_search_action")
        waitTag("topbar_search_input")
        // Compose text input, not `adb input text`: run 43688049790 (api36 run 2) lost the shell
        // keystrokes when they arrived before the field had focus.
        rule.onNodeWithTag("topbar_search_input", true).performTextInput("yumei")
        // Ranked off the main thread after a 120 ms pause in typing (MTPlayerApp produceState).
        val ok = runCatching { rule.waitUntil(10_000) { has("topbar_suggestions") }; true }.getOrDefault(false)
        val typed = runCatching { rule.onNodeWithTag("topbar_search_input", true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text }.getOrNull()
        log("h10: field text='$typed' suggestions=$ok")
        assertTrue("no 'topbar_suggestions' for field text '$typed' · ${FirstRun.onScreen(rule)}", ok)
        tap("search_close_button")
        waitGone("topbar_search_input")
    }

    @Test fun h13b_supportPageOpensAndBackCloses() {
        // Opened from the support reminder card and the Inbox; same AppPages host as the inbox.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            dev.asfakul.yumeiro.ui.screens.extras.AppPages.open(dev.asfakul.yumeiro.ui.screens.extras.AppPages.Page.SUPPORT)
        }
        waitTag("support_screen")
        back(); waitGone("support_screen")
        waitTag("home_screen_root")
    }

    @Test fun h12_continueWidgetIsOffered() {
        val providers = AppWidgetManager.getInstance(ctx).installedProviders.filter { it.provider.packageName == ctx.packageName }
        log("widgets: ${providers.map { it.provider.className }}")
        assertTrue("no Continue widget in ${providers.map { it.provider.className }}", providers.any { it.provider.className.endsWith("ContinueWidget") || it.provider.className.contains("Continue") })
    }
}
