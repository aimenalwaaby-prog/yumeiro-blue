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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 corrections group N in the real app, phone and TV: item 3 (Music opens on online audio, its icon opens the
 * Online / Offline sheet, no page repeats Settings), item 4 (Library Tools sheet; Library <-> Reading keeps one dock).
 * Log tag YuR31cN; R31CN_RESULT_<x> PASS; shots r31c_n_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31cMusicLibraryDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR31cN", s)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun has(tag: String) = count(tag) > 0
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun tap(tag: String) { FirstRun.tapVisible(rule, tag); settle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31c_n_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun title(): String = rule.onAllNodesWithTag("music_title", false).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""

    @Test fun a_musicOpensOnlineAndItsIconOpensOnlineOffline() {
        FirstRun.toTabs(rule); settle()
        tap("nav_tab_music")
        wait("Music opens on online audio") { has("youtube_music_home") }
        assertEquals("no page repeats Settings", 0, count("topbar_settings_action"))
        FirstRun.shot("r31c_n_music_online")
        tap("music_source_action")
        wait("Online / Offline sheet") { has("music_source_sheet") }
        assertTrue("Online and Offline offered", has("music_source_online") && has("music_source_device"))
        FirstRun.shot("r31c_n_music_sheet")
        tap("music_source_device")
        wait("device audio after Offline") { !has("music_source_sheet") && "On device" in title() }
        FirstRun.shot("r31c_n_music_device")
        Espresso.pressBack(); settle()
        wait("Back returns to online audio") { has("youtube_music_home") }
        log("R31CN_RESULT_A PASS")
    }

    @Test fun b_libraryToolsOpenFromTheToolsIcon() {
        FirstRun.toTabs(rule); settle()
        tap("nav_tab_library")
        wait("Library with its Tools icon") { has("library_tools_action") }
        assertEquals("the tools are not on the page", 0, count("lib_sc_videos"))
        assertEquals("no page repeats Settings", 0, count("topbar_settings_action"))
        tap("library_tools_action")
        wait("Library tools sheet") { has("library_tools_sheet") && has("lib_sc_videos") && has("lib_sc_reading") && has("lib_eq_card") }
        FirstRun.shot("r31c_n_library_tools")
        tap("lib_sc_reading")
        wait("Reading opened from the sheet") { has("reading_library") && !has("library_tools_sheet") }
        log("R31CN_RESULT_B PASS")
    }

    /** The bar link Reading is a sub-page: the dock must stay the same one (never two docks, never a jump). */
    @Test fun c_libraryReadingKeepsOneDock() {
        assumeFalse("the TV layout has the rail, no dock", Edition.isTv)
        FirstRun.toTabs(rule); FirstRun.touchMode(); settle()
        tap("nav_tab_library")
        wait("Library") { has("library_tools_action") }
        val top0 = rule.onAllNodesWithTag("mt_bottom_navigation_bar", true).fetchSemanticsNodes().first().boundsInRoot.top
        var most = 0
        for (hop in listOf("nav_tab_reading", "nav_tab_library", "nav_tab_reading", "nav_tab_music")) {
            FirstRun.tapVisible(rule, hop)
            val t0 = SystemClock.uptimeMillis()
            while (SystemClock.uptimeMillis() - t0 < 900) {
                most = maxOf(most, count("mt_bottom_navigation_bar"))
                SystemClock.sleep(16)
            }
            settle(400)
            val bars = rule.onAllNodesWithTag("mt_bottom_navigation_bar", true).fetchSemanticsNodes()
            assertEquals("one dock on $hop", 1, bars.size)
            assertEquals("the dock does not jump on $hop", top0, bars.first().boundsInRoot.top, 2f)
            if (hop == "nav_tab_reading") assertTrue("Reading keeps the tabs' top nav (no back arrow)", has("bar_page_title"))
            FirstRun.shot("r31c_n_dock_$hop")
        }
        assertEquals("a second dock appeared while switching pages", 1, most)
        log("R31CN_RESULT_C PASS")
    }
}
