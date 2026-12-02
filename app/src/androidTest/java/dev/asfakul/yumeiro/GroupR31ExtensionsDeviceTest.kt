/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §7 (group E2) in the real app: Settings → Extensions has Anime / Manga / Novel shelves, a tools sheet holding
 * search / filter / providers / all repos / add / help, help for every provider, built-in on top and the All repos page.
 * Log tag YuR31Ext; R31EXT_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31ExtensionsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val helps = listOf("cloudstream", "aniyomi", "mihon", "stremio", "mangayomi", "scripts", "novels")
    private fun log(s: String) = Log.i("YuR31Ext", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun selected(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrElse(SemanticsProperties.Selected) { false } == true
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_ext_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun tap(tag: String) { wait("tag $tag") { has(tag) }; FirstRun.tapVisible(rule, tag); settle(500) }
    private fun openExtensions() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_layer_home") && has("settings_home") }
        settle()
        rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_extensions"))
        settle(400)
        tap("settings_cat_extensions")
        wait("Extensions page") { has("extensions_screen") && has("ext_shelf_tabs") }
        settle()
    }

    @Test fun a_shelvesAndBuiltInOnTop() {
        openExtensions()
        for (m in listOf("anime", "manga", "novel")) wait("shelf tab $m") { has("ext_shelf_$m") }
        wait("Anime selected first") { selected("ext_shelf_anime") }
        wait("built-in on top of Anime") { has("extensions_official") }
        for (gone in listOf("extensions_sources_hub", "extensions_add", "extensions_filter", "guide_cloudstream_help"))
            assertFalse("header icon $gone is still there", has(gone))
        FirstRun.shot("r31_ext_a_anime")
        tap("ext_shelf_manga"); wait("Manga selected") { selected("ext_shelf_manga") }
        assertFalse("built-in is an Anime shelf item", has("extensions_official"))
        wait("Manga shows its rows or its empty state") { has("ext_row") || has("extensions_empty") }
        FirstRun.shot("r31_ext_a_manga")
        tap("ext_shelf_novel"); wait("Novel selected") { selected("ext_shelf_novel") }
        wait("Novel shows its rows or its empty state") { has("ext_row") || has("extensions_empty") }
        FirstRun.shot("r31_ext_a_novel")
        log("R31EXT_RESULT_A PASS")
    }

    @Test fun b_toolsSheetHoldsEveryTool() {
        openExtensions()
        tap("extensions_tools")
        wait("tools sheet") { has("ext_tools_sheet") }
        for (t in listOf("search", "filter", "providers", "repos", "add", "help")) wait("tool $t") { has("ext_tool_$t") }
        tap("ext_tool_add")
        for (a in listOf("any", "repo", "file", "link")) wait("add $a") { has("extensions_add_$a") }
        tap("ext_tool_help")
        for (h in helps) {
            rule.onNodeWithTag("ext_tools_sheet", true).let { runCatching { it.performScrollToNode(hasTestTag("ext_help_$h")) } }
            wait("help topic $h") { has("ext_help_$h") }
        }
        FirstRun.shot("r31_ext_b_tools")
        Espresso.pressBack(); settle()
        wait("sheet closed") { !has("ext_tools_sheet") }
        tap("extensions_tools"); tap("ext_tool_search")
        wait("search field from the tools sheet") { has("extensions_search") && !has("ext_tools_sheet") }
        log("R31EXT_RESULT_B PASS")
    }

    @Test fun c_allReposPage() {
        openExtensions()
        tap("extensions_tools"); tap("ext_tool_repos")
        wait("All repos page") { has("ext_all_repos") }
        wait("repo rows or the empty note") { has("ext_repo_row") || has("ext_all_repos_empty") }
        FirstRun.shot("r31_ext_c_repos")
        Espresso.pressBack(); settle()
        wait("back to Extensions") { has("extensions_screen") && !has("ext_all_repos") }
        log("R31EXT_RESULT_C PASS")
    }
}
