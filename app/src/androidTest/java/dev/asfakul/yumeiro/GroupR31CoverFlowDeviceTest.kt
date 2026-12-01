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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeLeft

/**
 * r31 §3 (C2b) in the real app: the Yumix banner is a 3D fan cover-flow of at most five titles, edge to
 * edge from the top of the screen on phones (under the status bar and the floating header), its only
 * action "View details"; a swipe moves the middle title and View details opens it. Log tag YuR31Cover;
 * R31COVER_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31CoverFlowDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR31Cover", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_cover_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInRoot
    private fun title(): String = rule.onAllNodesWithTag("online_hero_title", true).fetchSemanticsNodes().first()
        .config[SemanticsProperties.Text].joinToString { it.text }

    private fun openBanner() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix banner", 120_000) { has("online_hero_card") && has("online_hero_title") }
        settle(1_500)
    }

    @Test fun a_coverFlowLayout() {
        openBanner()
        val cards = count("online_hero_card") + count("online_hero_side")
        log("R31COVER a cards=$cards hero=${bounds("online_hero")} card=${bounds("online_hero_card")}")
        assertEquals("one middle card", 1, count("online_hero_card"))
        assertTrue("at most five cards ($cards)", cards in 1..5)
        assertEquals("only View details", 1, count("online_hero_details"))
        assertFalse("no Play on the banner", has("online_hero_play"))
        assertFalse("no Resume slide on the banner", has("online_hero_resume"))
        if (!Edition.isTv) {
            assertEquals("banner starts at the top edge, under the status bar", 0f, bounds("online_hero").top, 1f)
            assertTrue("cards sit below the floating header", bounds("online_hero_card").top >= bounds("yumix_header").bottom - 1f)
            if (has("online_categories")) assertTrue("cards sit below the chips", bounds("online_hero_card").top >= bounds("online_categories").bottom - 1f)
        }
        val screenBottom = bounds("app_root_scaffold").bottom
        assertTrue("View details is on screen", bounds("online_hero_details").bottom <= screenBottom + 1f)
        FirstRun.shot("r31_cover_a_layout")
        log("R31COVER_RESULT_A PASS")
    }

    @Test fun b_swipeMovesTheMiddleTitle() {
        assumeTrue("touch screens", !Edition.isTv)
        openBanner()
        if (count("online_hero_side") == 0) { log("R31COVER b only one title, nothing to swipe"); return }
        val before = title()
        rule.onAllNodesWithTag("online_hero_strip", true)[0].performTouchInput { swipeLeft() }
        wait("a new middle title after the swipe", 5_000) { title() != before }
        settle(800)
        FirstRun.shot("r31_cover_b_swiped")
        log("R31COVER b before=$before after=${title()}")
        log("R31COVER_RESULT_B PASS")
    }

    @Test fun c_viewDetailsOpensTheTitle() {
        openBanner()
        val name = title()
        rule.onAllNodesWithTag("online_hero_details", true)[0].performClick()
        wait("details page for $name", 30_000) { has("online_detail_screen") }
        FirstRun.shot("r31_cover_c_details")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        wait("back on the banner") { has("online_hero") }
        log("R31COVER_RESULT_C PASS")
    }
}
