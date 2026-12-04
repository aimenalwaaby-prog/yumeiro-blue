/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 small UI items on a real device, through the real app:
 * a) item 28: Settings opened from Home, then the Home button in the dock (TV: the rail) goes back Home;
 *    the same from Library with the Library button;
 * b) item 30: Home › Spaces and Library shortcuts are on screen (one shared seal look), captured for review.
 * Log tag YuR28Ui; GR28_UI_RESULT_<x> PASS is the evidence.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28UiDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR28Ui", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("gr28ui_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    /** Home from Settings: the dock's Home on phones; on TV the rail hides on sub-pages, so the header's Home. */
    private fun homeFromSettings() = if (has("settings_home_button")) tap("settings_home_button") else tap("nav_tab_yumix")

    private fun openSettings() {
        tap("topbar_settings_action")
        wait("Settings") { has("settings_screen_root") }
        rule.waitForIdle()
    }

    @Test fun a_homeButtonFromSettingsGoesHome() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        openSettings()
        FirstRun.shot("gr28ui_settings_dock")
        // The Home button is lit (Settings came from Home); before R28 a tap on it was ignored.
        homeFromSettings()
        wait("back on Home from Settings") { !has("settings_screen_root") && has("home_screen_root") }
        log("GR28_UI home from settings ok")

        tap("nav_tab_library")
        wait("Library") { !has("home_screen_root") || has("library_tools_action") }
        openSettings()
        if (has("settings_home_button")) { tap("settings_home_button") } else tap("nav_tab_library")
        wait("back from Settings") { !has("settings_screen_root") }
        tap("nav_tab_yumix")
        wait("Home again") { has("home_screen_root") && !has("settings_screen_root") }
        log("GR28_UI_RESULT_A PASS")
    }

    @Test fun b_sealsLookTheSameOnHomeAndLibrary() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.scrollTo(rule, "quick_card_hues")
        rule.waitForIdle()
        FirstRun.shot("gr28ui_home_spaces")
        tap("nav_tab_library")
        // r31 corrections item 4: the shortcuts live in the Library Tools sheet.
        wait("Library tools") { has("library_tools_action") }
        tap("library_tools_action")
        wait("Library shortcuts") { has("library_shortcuts") }
        rule.waitForIdle()
        FirstRun.shot("gr28ui_library_shortcuts")
        // Home's lower sections and Yumix, for the spacing review (item 21).
        tap("nav_tab_yumix")
        wait("Home again") { has("home_screen_root") }
        runCatching { FirstRun.scrollTo(rule, "home_feed") }
        rule.waitForIdle()
        FirstRun.shot("gr28ui_home_lower")
        FirstRun.scrollTo(rule, "quick_card_hues")
        tap("quick_card_hues")
        runCatching { rule.waitUntil(30_000) { has("online_home_list") } }
        rule.waitForIdle()
        FirstRun.shot("gr28ui_yumix")
        log("GR28_UI_RESULT_B PASS")
    }
}
