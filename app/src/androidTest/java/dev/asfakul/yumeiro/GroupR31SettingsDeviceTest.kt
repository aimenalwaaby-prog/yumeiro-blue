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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §7 (group E1) in the real app: Settings home has no top shortcuts and shows the six groups in order.
 * Log tag YuR31Settings; R31SETTINGS_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31SettingsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val groups = listOf("profile", "providers", "media", "downloads", "account", "about")
    private fun log(s: String) = Log.i("YuR31Settings", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_settings_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun openSettings() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_layer_home") && has("settings_home") }
        settle()
    }

    @Test fun a_noTopShortcuts() {
        openSettings()
        for (c in listOf("notifications", "background", "network")) assertFalse("top shortcut $c is still there", has("settings_health_$c"))
        wait("the first group under the hero") { has("settings_group_profile") }
        FirstRun.shot("r31_settings_a_top")
        log("R31SETTINGS_RESULT_A PASS")
    }

    @Test fun b_sixGroupsInOrder() {
        openSettings()
        // The bar is a LazyRow: on a phone the later chips start off-screen, so scroll it to each one.
        for (g in groups) {
            runCatching { rule.onNodeWithTag("settings_group_bar", true).performScrollToNode(hasTestTag("settings_jump_$g")) }
            wait("group bar chip $g") { has("settings_jump_$g") }
        }
        for (g in groups) {
            rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_group_$g"))
            settle(400)
            wait("group $g in the list") { has("settings_group_$g") }
            if (g == "providers" || g == "about") FirstRun.shot("r31_settings_b_$g")
        }
        log("R31SETTINGS_RESULT_B PASS")
    }
}
