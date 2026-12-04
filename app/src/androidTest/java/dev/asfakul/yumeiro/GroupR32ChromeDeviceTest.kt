/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r32 item 18 in the real app: the top nav hides on scroll on every bar page (not only Yumix) and
 * comes back at the top; every bar page runs under the see-through dock. Log tag YuR32Chrome;
 * R32CHROME_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR32ChromeDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR32Chrome", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r32_chrome_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInRoot
    private fun rootBottom() = bounds("app_root_scaffold").bottom

    private fun openTab(tab: String, page: String) {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, tab); settle()
        wait("$page on screen") { has(page) }
        settle(1_200)
    }

    private fun drag(tag: String, dy: Float) {
        rule.onAllNodesWithTag(tag, true)[0].performTouchInput {
            down(center); repeat(12) { moveBy(Offset(0f, dy)); advanceEventTime(16) }; up()
        }
    }

    @Test fun a_libraryTopNavHidesOnScrollAndReturnsAtTheTop() {
        assumeTrue("phones (the TV nav stays put for the remote)", !Edition.isTv)
        // r33: a fresh Library is shorter than the screen (nothing scrolls, so the nav rightly stays, run 47035623539).
        // Twelve playlists (six rows) make it a page that scrolls, as a real user's Library does.
        FirstRun.toTabs(rule); settle()
        val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java]
        rule.runOnUiThread { repeat(12) { vm.createPlaylist("R32 chrome $it") } }
        settle(1_500)
        openTab("nav_tab_library", "library_screen_root")
        val shown = bounds("app_top_nav")
        assertTrue("top nav shown at the top ($shown)", shown.top >= -1f && shown.height > 10f)
        drag("library_screen_root", -45f)
        settle(600)
        val away = bounds("app_top_nav")
        FirstRun.shot("r32_chrome_a_hidden")
        log("R32CHROME a shown=$shown away=$away")
        assertTrue("top nav slid away after scrolling down ($away)", away.bottom <= 1f)
        val page = bounds("tab_pager")
        assertTrue("the page took the nav's room (${page.top} < ${shown.bottom})", page.top < shown.bottom - 10f)
        drag("library_screen_root", 30f)
        settle(400)
        log("R32CHROME a partly-up=${bounds("app_top_nav")}")
        repeat(6) { drag("library_screen_root", 80f); settle(200) }
        wait("top nav back at the top", 5_000) { bounds("app_top_nav").top >= -1f && bounds("app_top_nav").bottom > shown.bottom - 2f }
        FirstRun.shot("r32_chrome_a_back")
        log("R32CHROME_RESULT_A PASS")
    }

    @Test fun b_tabPagesRunUnderTheDock() {
        assumeTrue("phones (the TV has a rail, no dock)", !Edition.isTv)
        for ((tab, page) in listOf("nav_tab_library" to "library_screen_root", "nav_tab_music" to "tab_pager")) {
            openTab(tab, page)
            val dock = bounds("mt_bottom_navigation_bar")
            val pager = bounds("tab_pager")
            log("R32CHROME b $tab pager=$pager dock=$dock root=${rootBottom()}")
            assertTrue("$tab: the page runs under the dock (pager bottom ${pager.bottom}, dock top ${dock.top})", pager.bottom >= rootBottom() - 1f && pager.bottom > dock.top)
            FirstRun.shot("r32_chrome_b_" + tab.removePrefix("nav_tab_"))
        }
        log("R32CHROME_RESULT_B PASS")
    }

    @Test fun c_readingAndSettingsRunUnderTheDock() {
        assumeTrue("phones (the TV has a rail, no dock)", !Edition.isTv)
        for ((tab, page) in listOf("nav_tab_reading" to "reading_page", "nav_tab_settings" to "settings_home")) {
            openTab(tab, page)
            val dock = bounds("mt_bottom_navigation_bar")
            val b = bounds(page)
            log("R32CHROME c $tab page=$b dock=$dock root=${rootBottom()}")
            assertTrue("$tab: the page runs under the dock (${b.bottom} vs dock top ${dock.top})", b.bottom >= rootBottom() - 1f && b.bottom > dock.top)
            FirstRun.shot("r32_chrome_c_" + tab.removePrefix("nav_tab_"))
        }
        // Reading keeps the tabs' top nav, and it hides on scroll there too (when the shelf is long enough to scroll).
        FirstRun.clickTag(rule, "nav_tab_reading"); settle()
        wait("Reading top nav") { has("app_top_nav") }
        log("R32CHROME_RESULT_C PASS")
    }

    @Test fun d_tvKeepsItsHeader() {
        assumeTrue("TV only", Edition.isTv)
        openTab("nav_tab_library", "library_screen_root")
        val shown = bounds("app_top_nav")
        FirstRun.shot("r32_chrome_d_tv")
        log("R32CHROME d tv nav=$shown")
        assertTrue("TV top nav stays at the top ($shown)", shown.top >= -1f && shown.height > 10f)
        log("R32CHROME_RESULT_D PASS")
    }
}
