/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.Profiles
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r37 Group A in the real app (phone and TV):
 *  a: Library › Tools has Your activity (no card on the page); the Video tab has category tabs, a long-press sets
 *     a title's category and the tab shows it.
 *  b: Settings › Who's Watching? shows its switches; the picker switch is saved.
 * Log tag YuR37Lib; R37LIB_RESULT_<x> PASS. Shots r37_lib_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR37LibraryDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val show = OnlineItem("Yu Cat Show", "yucat://show", "YuCatApi", null)

    private fun log(s: String) = Log.i("YuR37Lib", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r37_lib_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private fun pill(t: String) { runCatching { rule.onNodeWithTag("lib_cat_video_tabs", true).performScrollToNode(hasTestTag(t)) }; settle(400) }

    @Before fun seed() {
        OnlineBookmarks.save(ctx, show, OnlineBookmarks.Status.PLAN)
    }

    @After fun clean() {
        runCatching { OnlineBookmarks.remove(ctx, show.api, show.url) }
        runCatching { Profiles.setAskPicker(ctx, true) }
    }

    @Test fun a_libraryToolsAndCategories() {
        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_library") }
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("Library page") { has("library_screen_root") }
        assertTrue("no activity card on the page", !has("lib_stats_entry"))
        FirstRun.tapVisible(rule, "library_tools_action"); settle()
        wait("Your activity in Library tools") { has("library_tools_sheet") && has("lib_sc_activity") }
        FirstRun.shot("r37_lib_a_tools")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); settle()
        runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag("lib_cat_video")) }; settle(400)
        // The category pills are a sideways list: later ones are composed once scrolled to, as a person swipes.
        wait("category tabs") { has("lib_cat_video") && has("lib_cat_video_watching") }
        pill("lib_cat_video_planning")
        wait("Planning pill") { has("lib_cat_video_planning") }
        runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag("lib_shelf_title")) }; settle(400)
        wait("saved show") { hasText("Yu Cat Show") }
        rule.onAllNodesWithTag("lib_shelf_title", true).onFirst().performTouchInput { longClick() }; settle()
        wait("pick sheet") { has("lib_cat_pick_sheet") }
        FirstRun.shot("r37_lib_a_pick")
        FirstRun.tapVisible(rule, "lib_cat_pick_completed"); settle(300)
        FirstRun.tapVisible(rule, "lib_cat_pick_save"); settle()
        wait("moved to Completed") { OnlineBookmarks.get(show.api, show.url)?.status == OnlineBookmarks.Status.COMPLETED }
        runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag("lib_cat_video")) }; settle(400)
        pill("lib_cat_video_completed"); FirstRun.tapVisible(rule, "lib_cat_video_completed"); settle()
        wait("Completed tab shows it") { hasText("Yu Cat Show") }
        pill("lib_cat_video_dropped"); FirstRun.tapVisible(rule, "lib_cat_video_dropped"); settle()
        wait("Dropped tab is empty") { has("lib_cat_empty") && !hasText("Yu Cat Show") }
        FirstRun.shot("r37_lib_a_tabs")
        assertTrue(LibraryCategories.Store.state(LibraryCategories.Domain.VIDEO).value.categories.size >= 6)
        log("R37LIB_RESULT_A PASS")
    }

    @Test fun b_whosWatchingSettingsPage() {
        FirstRun.toTabs(rule)
        dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.WHOS_WATCHING)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_settings") }
        FirstRun.clickTag(rule, "nav_tab_settings"); settle()
        wait("Who's Watching page") { has("whos_watching_settings") && has("ww_ask") && has("ww_lock") }
        FirstRun.shot("r37_lib_b_whos_watching")
        FirstRun.tapVisible(rule, "ww_ask"); settle()
        wait("picker switch saved") { !Profiles.askPicker(ctx) }
        log("R37LIB_RESULT_B PASS")
    }
}
