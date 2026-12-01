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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §3 / §6 (C2c) in the real app: Yumix shows nothing until the Yumeiro extension is on (Turn on brings
 * the feed back), and with the network really off Yumix shows the Gallery, back to the feed when it returns.
 * Log tag YuR31Feed; R31FEED_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31YumixFeedDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR31Feed", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_feed_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun shell(cmd: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd).close()
    }
    private fun network(on: Boolean) {
        val v = if (on) "enable" else "disable"
        shell("svc wifi $v"); shell("svc data $v")
    }
    private fun openYumix() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix", 30_000) { has("online_home") }
    }

    @Test fun a_yumeiroOffShowsOnlyTheAskAndTurnOnBringsTheFeed() {
        openYumix()
        try {
            dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
            rule.activityRule.scenario.recreate()
            settle(1_500)
            wait("the Turn on ask", 60_000) { has("yumix_needs_yumeiro") }
            settle()
            assertFalse("no banner while Yumeiro is off", has("online_hero"))
            assertFalse("no feed list while Yumeiro is off", has("online_home_list"))
            FirstRun.shot("r31_feed_a_ask")
            FirstRun.clickTag(rule, "yumix_needs_yumeiro_primary")
            wait("the feed after Turn on", 120_000) { !has("yumix_needs_yumeiro") && has("online_hero") }
            settle(1_500)
            assertFalse("the ask is gone", has("yumix_needs_yumeiro"))
            FirstRun.shot("r31_feed_a_back")
        } finally {
            dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
        }
        log("R31FEED_RESULT_A PASS")
    }

    @Test fun b_offlineYumixShowsTheGallery() {
        // The TV emulator keeps Ethernet up when Wi-Fi and data go off, so it never goes offline; the offline switch
        // itself is covered for every device class by AppNavigationCrashTest.offlineYumixShowsTheGallery.
        org.junit.Assume.assumeFalse("Ethernet stays up when Wi-Fi and data go off (TV emulator)", FirstRun.hasEthernet())
        openYumix()
        wait("the banner", 120_000) { has("online_hero") }
        try {
            network(false)
            wait("the Gallery offline", 30_000) { has("video_screen_root") && !has("online_home") }
            settle()
            assertFalse("Yumix itself is not an offline notice", has("offline_notice_videos"))
            FirstRun.shot("r31_feed_b_offline")
        } finally {
            network(true)
        }
        wait("the feed back online", 60_000) { has("online_home") }
        log("R31FEED_RESULT_B PASS")
    }
}
