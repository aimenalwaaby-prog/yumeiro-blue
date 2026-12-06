/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §3 (C2a) in the real app: the floating Yumix header (logo + name + greeting; Search, Notifications,
 * Extensions; no Settings), the 拡張 strip gone, the header hiding while the feed scrolls down and coming
 * back when it stops, and Extensions + Market in Settings. Log tag YuR31Header; R31HEADER_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31YumixHeaderDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR31Header", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_header_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInRoot

    private fun openYumix() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix logo in the header") { has("yumix_logo") }
    }

    @Test fun a_headerLayout() {
        openYumix()
        assertTrue("Search", has("topbar_search_action"))
        assertTrue("Notifications", has("topbar_inbox_action"))
        assertFalse("no Settings action on Yumix", has("topbar_settings_action"))
        assertFalse("the 拡張 strip is gone", has("online_extension_bar"))
        assertFalse("Market moved to Settings", has("online_market"))
        assertFalse("Extensions moved to Settings", has("online_extensions"))
        // r31c group L (owner): the Yumeiro logo and name replaced the greeting on Yumix.
        assertTrue("Yumeiro logo in the header · ${FirstRun.onScreen(rule)}", has("yumix_logo"))
        if (!Edition.isTv) {
            wait("floating header on phones") { has("yumix_header") }
            assertEquals("header floats at the top edge", 0f, bounds("yumix_header").top, 1f)
        }
        FirstRun.shot("r31_header_a_layout")
        log("R31HEADER_RESULT_A PASS")
    }

    /** r31c group L (owner): "header hidden until top": it stays away after the scroll stops and returns at the top. */
    @Test fun b_hidesWhileScrollingDownAndReturnsWhenItStops() {
        assumeTrue("phones (the TV header stays put for the remote)", !Edition.isTv)
        openYumix()
        wait("Yumix feed", 120_000) { has("online_home_list") }
        settle(2_000)
        val list = rule.onAllNodesWithTag("online_home_list", true)[0]
        val shown = bounds("yumix_header")
        list.performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, -40f)); advanceEventTime(16) } }
        settle(500)
        val during = bounds("yumix_header")
        FirstRun.shot("r31_header_b_hidden")
        log("R31HEADER b shown=$shown during=$during")
        assertTrue("header slides up while the feed scrolls down ($during)", during.bottom <= 1f)
        list.performTouchInput { up() }
        settle(1_500)
        assertTrue("header stays hidden away from the top (${bounds("yumix_header")})", bounds("yumix_header").bottom <= 1f)
        list.performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f, durationMillis = 300) }
        settle(800)
        list.performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f, durationMillis = 300) }
        wait("header back at the top", 5_000) { bounds("yumix_header").top >= -1f && bounds("yumix_header").bottom > shown.bottom - 2f }
        settle(600)
        log("R31HEADER b back=${bounds("yumix_header")}")
        FirstRun.shot("r31_header_b_back")
        log("R31HEADER_RESULT_B PASS")
    }

    @Test fun c_settingsOpensExtensionsAndMarket() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_settings")
        wait("Settings") { has("settings_home") }
        FirstRun.scrollTo(rule, "settings_cat_extensions")
        FirstRun.clickTag(rule, "settings_cat_extensions")
        wait("Extensions page from Settings") { has("extensions_screen") }
        FirstRun.shot("r31_header_c_extensions")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        wait("back on Settings") { has("settings_home") }
        FirstRun.scrollTo(rule, "settings_cat_extension_market")
        FirstRun.clickTag(rule, "settings_cat_extension_market")
        wait("Market from Settings", 30_000) { has("market_screen") }
        FirstRun.shot("r31_header_c_market")
        log("R31HEADER_RESULT_C PASS")
    }
}
