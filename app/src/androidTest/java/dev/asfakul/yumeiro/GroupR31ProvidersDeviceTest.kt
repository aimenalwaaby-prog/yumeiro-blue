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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §7 (group E3) in the real app: Settings → Providers lists every provider by Video / Manga / Novel and each
 * row opens the page that manages it. Log tag YuR31Prov; R31PROV_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31ProvidersDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val rows = mapOf(
        "video" to listOf("cloudstream", "aniyomi", "sora", "js", "stremio", "nuvio", "vega", "scripts", "servers"),
        "manga" to listOf("mihon", "js_manga", "sora_manga"),
        "novel" to listOf("novel_lnreader", "novel_legado", "novel_mangayomi", "novel_sora"),
    )
    private fun log(s: String) = Log.i("YuR31Prov", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_prov_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun scrollTo(tag: String) {
        runCatching { rule.onNodeWithTag("src_home", true).performScrollToNode(hasTestTag(tag)) }
        settle(300)
    }
    private fun openProviders() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_layer_home") && has("settings_home") }
        settle()
        rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_sources"))
        settle(400)
        wait("Providers row in Settings") { rule.onAllNodesWithText("Providers", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        FirstRun.tapVisible(rule, "settings_cat_sources")
        wait("Providers page") { has("src_home") }
        settle()
    }

    @Test fun a_everyProviderBySection() {
        openProviders()
        wait("page title Providers") { rule.onAllNodesWithText("Providers", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        FirstRun.shot("r31_prov_a_top")
        for ((section, tags) in rows) {
            scrollTo("src_section_$section")
            wait("section $section") { has("src_section_$section") }
            for (t in tags) { scrollTo("src_page_$t"); wait("row $t") { has("src_page_$t") } }
            FirstRun.shot("r31_prov_a_$section")
        }
        log("R31PROV_RESULT_A PASS")
    }

    @Test fun b_rowsOpenTheirPages() {
        openProviders()
        scrollTo("src_page_sora"); FirstRun.tapVisible(rule, "src_page_sora")
        wait("Sora opens Script repos") { has("src_route_scripts") }
        Espresso.pressBack(); settle()
        wait("back on Providers") { has("src_home") }
        scrollTo("src_page_novel_lnreader"); FirstRun.tapVisible(rule, "src_page_novel_lnreader")
        wait("LNReader opens Novel sources") { has("novel_sources") }
        FirstRun.shot("r31_prov_b_novels")
        log("R31PROV_RESULT_B PASS")
    }
}
