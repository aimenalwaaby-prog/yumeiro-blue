/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 17 (Settings navigation), through the real app on phone and TV:
 * a) searching a setting's own name ("Clear search history") lists the setting itself, not only its page; opening
 *    it lands on Privacy with that row on screen (it sits below the fold, so the page must scroll to it);
 * b) the group bar jumps straight to "System" and marks that chip selected; then "You" brings the list back up
 *    and the selection follows.
 * Before the fix there was no setting-level result and no group bar. Log tag YuR28SettingsNav.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR28SettingsNavDeviceTest {
    @get:Rule(order = 0) val motion = AnimationsOnRule()
    @get:Rule(order = 1) val hang = HangDumpRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR28SettingsNav", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("gr28set_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    private fun displayed(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).onFirst().assertIsDisplayed(); true }.getOrDefault(false)
    private fun selected(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Selected) == true

    private fun openSettings() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        tap("topbar_settings_action")
        wait("Settings") { has("settings_layer_home") }
        rule.waitForIdle()
    }

    @Test fun a_searchingASettingOpensItsRow() {
        openSettings()
        if (!has("settings_search")) tap("settings_search_open")
        wait("search field") { has("settings_search") }
        rule.onAllNodesWithTag("settings_search", true).onFirst().performTextInput("Clear search history")
        rule.waitForIdle()
        wait("a result that names the setting itself") { has("settings_hit_privacy_0") }
        FirstRun.shot("gr28set_a_results")
        val label = rule.onAllNodesWithTag("settings_hit_privacy_0", true).fetchSemanticsNodes().first()
            .let { n -> buildList { n.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }; n.children.forEach { c -> c.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) } } } }
        log("hit texts=$label")
        rule.onAllNodesWithTag("settings_hit_privacy_0", true).onFirst().performClick()
        wait("Privacy page") { has("settings_page_privacy") }
        wait("the Clear search history row is on screen", 20_000) { displayed("privacy_clear_search") }
        FirstRun.shot("gr28set_a_row")
        log("GR28_SETTINGS_RESULT_a PASS")
    }

    @Test fun b_groupBarJumpsAndShowsWhereYouAre() {
        openSettings()
        wait("group bar") { has("settings_jump_profile") }
        assertTrue("Profile is selected at the top", selected("settings_jump_profile"))
        // On a phone the last chips start off-screen: swipe the bar to System like a person would.
        rule.onNodeWithTag("settings_group_bar", true).performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_jump_account"))
        wait("Account chip in the bar") { has("settings_jump_account") }
        tap("settings_jump_account")
        wait("Account group in view", 15_000) { displayed("settings_group_account") }
        wait("Account chip selected", 10_000) { selected("settings_jump_account") }
        assertEquals("only one chip selected", false, selected("settings_jump_profile"))
        FirstRun.shot("gr28set_b_system")
        // The bar follows the list: after the jump to System, scrolling back to the top brings the You chip back.
        rule.onNodeWithTag("settings_group_bar", true).performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_jump_profile"))
        tap("settings_jump_profile")
        wait("Profile group in view", 15_000) { displayed("settings_group_profile") }
        wait("Profile chip selected", 10_000) { selected("settings_jump_profile") }
        log("GR28_SETTINGS_RESULT_b PASS")
    }
}
