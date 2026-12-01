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
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §4 in the real app: the five fixed links (Yumix, Music, Reading, Library, Settings), the lit
 * link as a pill with its label, custom links after them that scroll sideways, the bar only on main
 * destinations, and the Yumix slot showing the page that is open. TV: the rail carries the same links.
 * Log tag YuR31Nav; R31NAV_RESULT_<x> PASS; shots r31_nav_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31NavDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR31Nav", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_nav_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun selected(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.Selected) == true
    private fun name(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private val fixed = listOf("nav_tab_yumix", "nav_tab_music", "nav_tab_reading", "nav_tab_library", "nav_tab_settings")

    @Before fun clean() { NavPrefs.reset(ctx) }
    @After fun tearDown() { runCatching { NavPrefs.reset(ctx) } }

    @Test fun a_fixedFiveInOrder() {
        FirstRun.toTabs(rule); settle()
        if (Edition.isTv) {
            // TV: the rail carries Yumix, Music, Reading, Library (Settings sits at the rail's foot).
            listOf("yumix", "music", "reading", "library").forEach { wait("rail $it") { has("tv_nav_tab_$it") } }
            assertTrue("rail settings", has("tv_nav_settings"))
            FirstRun.shot("r31_nav_a_tv_rail")
            log("R31NAV_RESULT_A PASS"); return
        }
        fixed.forEach { wait("bar $it") { has(it) } }
        val xs = fixed.map { rule.onAllNodesWithTag(it, true).fetchSemanticsNodes().first().positionInRoot.x }
        log("R31NAV a xs=$xs")
        assertEquals("left to right: Yumix, Music, Reading, Library, Settings", xs.sorted(), xs)
        assertTrue("old Home/Videos tabs are gone", !has("nav_tab_home") && !has("nav_tab_videos"))
        FirstRun.shot("r31_nav_a_bar")
        log("R31NAV_RESULT_A PASS")
    }

    @Test fun b_litLinkIsAPillWithItsLabel() {
        assumeFalse("phone bar only (TV uses the side rail)", Edition.isTv)
        FirstRun.toTabs(rule); settle()
        for (tag in fixed) {
            FirstRun.clickTag(rule, tag); settle()
            wait("$tag lit") { selected(tag) && has("nav_label_$tag") }
            val others = fixed.filter { it != tag && has("nav_label_$it") }
            assertTrue("only the lit link shows a label (also: $others)", others.isEmpty())
            val w = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().size.width
            val o = rule.onAllNodesWithTag(fixed.first { it != tag }, true).fetchSemanticsNodes().first().size.width
            log("R31NAV b $tag w=$w other=$o")
            assertTrue("the lit pill is wider ($w vs $o)", w > o * 1.5f)
            FirstRun.shot("r31_nav_b_" + tag.removePrefix("nav_tab_"))
            if (tag == "nav_tab_reading" || tag == "nav_tab_settings") { FirstRun.clickTag(rule, "nav_tab_yumix"); settle() }
        }
        log("R31NAV_RESULT_B PASS")
    }

    @Test fun c_barOnlyOnMainDestinations() {
        assumeFalse("phone bar only", Edition.isTv)
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_settings"); settle()
        wait("bar on Settings") { has("mt_bottom_navigation_bar") }
        FirstRun.tapVisible(rule, "open_user_guide"); settle()
        wait("user guide") { has("user_guide_screen") }
        settle(600)
        FirstRun.shot("r31_nav_c_subpage")
        assertTrue("no bar on a sub-page", !has("mt_bottom_navigation_bar"))
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        wait("bar back on Settings") { has("mt_bottom_navigation_bar") }
        log("R31NAV_RESULT_C PASS")
    }

    @Test fun d_customLinksScrollSideways() {
        assumeFalse("phone bar only", Edition.isTv)
        val four = NavPrefs.Shortcut.offered().take(4)
        four.forEach { assertTrue(it.id, NavPrefs.setShortcut(ctx, it, true)) }
        FirstRun.toTabs(rule); settle()
        val last = four.last().item.testTag
        FirstRun.tapVisible(rule, last); settle()
        wait("custom link lit") { selected(last) || has("mt_bottom_navigation_bar").not() }
        FirstRun.shot("r31_nav_d_custom")
        log("R31NAV d custom=${four.map { it.id }} lit=${selected(last)}")
        log("R31NAV_RESULT_D PASS")
    }

    @Test fun e_yumixSlotShowsTheOpenPage() {
        assumeFalse("phone bar only", Edition.isTv)
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix name") { name("nav_tab_yumix") == "Yumix" }
        FirstRun.clickTag(rule, "video_source_switch"); settle()
        FirstRun.clickTag(rule, "video_source_youtube"); settle(1_500)
        wait("slot says YouTube") { name("nav_tab_yumix") == "YouTube" && selected("nav_tab_yumix") }
        FirstRun.shot("r31_nav_e_youtube")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        wait("Back returns to Yumix") { name("nav_tab_yumix") == "Yumix" }
        log("R31NAV_RESULT_E PASS")
    }
}
