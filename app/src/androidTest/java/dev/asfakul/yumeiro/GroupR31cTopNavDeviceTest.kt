/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.TopNavPrefs
import dev.asfakul.yumeiro.ui.screens.online.YumixHeader
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 corrections group L in the real app, phone and TV: item 1 (top nav reads Yumeiro with the official
 * mark, no greeting, at most 3 right icons, header hidden on scroll down until back at the top), item 13
 * (a pinned YouTube link never leaks into the Yumix tab), item 15 (re-tap Yumix → top).
 * Log tag YuR31cL; R31CL_RESULT_<x> PASS; shots r31c_l_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31cTopNavDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR31cL", s)
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun has(tag: String) = count(tag) > 0
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31c_l_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun name(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
    private val yumixTab get() = if (Edition.isTv) "tv_nav_tab_yumix" else "nav_tab_yumix"
    private fun openYumix() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, yumixTab); settle()
        wait("Yumix", 30_000) { has("online_home") }
    }
    private fun texts(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size

    @Before fun clean() { NavPrefs.reset(ctx); TopNavPrefs.reset(ctx) }
    @After fun tearDown() { runCatching { NavPrefs.reset(ctx); TopNavPrefs.reset(ctx) } }

    @Test fun a_topNavReadsYumeiroWithTheMarkAndNoGreeting() {
        openYumix()
        wait("the Yumeiro mark") { has("topbar_yumeiro_mark") }
        wait("Yumeiro title") { texts("Yumeiro") > 0 }
        for (g in listOf("Good morning", "Good afternoon", "Good evening", "Good night"))
            assertEquals("no greeting ($g)", 0, texts(g))
        val icons = listOf("topbar_search_action", "topbar_inbox_action", "topbar_assistant_action", "topbar_extensions_action", "online_filter").count { has(it) }
        log("R31cL a icons=$icons")
        assertTrue("at most 3 right icons ($icons)", icons <= TopNavPrefs.MAX)
        assertEquals("no AI sparkle unless picked", 0, count("topbar_assistant_action"))
        FirstRun.shot("r31c_l_a_topnav")
        // Picking Extensions + Yumeiro AI (Search kept) shows exactly those.
        rule.runOnIdle {
            TopNavPrefs.toggle(ctx, TopNavPrefs.Action.INBOX); TopNavPrefs.toggle(ctx, TopNavPrefs.Action.SHOW_VIDEOS)
            TopNavPrefs.toggle(ctx, TopNavPrefs.Action.ASSISTANT); TopNavPrefs.toggle(ctx, TopNavPrefs.Action.EXTENSIONS)
        }
        wait("picked icons") { has("topbar_extensions_action") && has("topbar_assistant_action") && !has("topbar_inbox_action") && !has("online_filter") }
        FirstRun.shot("r31c_l_a_picked")
        log("R31CL_RESULT_A PASS")
    }

    @Test fun b_headerStaysHiddenUntilBackAtTopAndRetapScrollsUp() {
        // The floating Yumix header (and its hide-on-scroll) is phone-only: TV keeps the rail and a fixed top bar
        // (yumixFloats = !tv). TV run 46924231813 failed here for that reason only; the rail re-tap is covered by
        // GroupR31cTopNavTest.railLightsThePinnedPageAndReportsRetap.
        assumeFalse("TV has no floating Yumix header", Edition.isTv)
        openYumix()
        wait("feed list", 120_000) { has("online_home_list") }
        settle(1_500)
        repeat(3) { rule.onNodeWithTag("online_home_list", true).performTouchInput { swipeUp() }; settle(300) }
        settle(1_500)
        log("R31cL b hidden=${YumixHeader.hidden.value}")
        assertTrue("header stays hidden after scrolling stops mid-feed", YumixHeader.hidden.value)
        FirstRun.shot("r31c_l_b_hidden")
        FirstRun.clickTag(rule, yumixTab); settle(1_500)
        wait("re-tap goes to the top and the header returns") { !YumixHeader.hidden.value && !YumixHeader.scrolled.value }
        FirstRun.shot("r31c_l_b_top")
        log("R31CL_RESULT_B PASS")
    }

    @Test fun c_pinnedYouTubeNeverLeaksIntoYumix() {
        assertTrue(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.YOUTUBE, true))
        FirstRun.toTabs(rule); settle()
        val yt = (if (Edition.isTv) "tv_" else "") + NavPrefs.Shortcut.YOUTUBE.item.testTag
        FirstRun.tapVisible(rule, yt); settle(1_500)
        wait("YouTube open") { has("youtube_home_list") || !has("online_home") }
        FirstRun.shot("r31c_l_c_youtube")
        FirstRun.clickTag(rule, yumixTab); settle(1_500)
        wait("Yumix tab shows the Yumix feed again", 30_000) { has("online_home") }
        if (!Edition.isTv) assertEquals("Yumix", name("nav_tab_yumix"))
        FirstRun.shot("r31c_l_c_yumix")
        log("R31CL_RESULT_C PASS")
    }
}
