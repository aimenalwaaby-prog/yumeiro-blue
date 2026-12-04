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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r28 item 9 in the real app (phone bar): pinned bar shortcuts move like the main tabs. The Compose clock is paused,
 * the bar item tapped, and the Home page (tag tab_pager) read part-way through the transition:
 *  - a shortcut right of the current tab: Home leaves the full width to the left (a sub-page push only moved it a
 *    third of the width, so it can never pass -0.34 w);
 *  - a shortcut left of the current tab: Home leaves to the right (a push always moved it left);
 *  - Home from a shortcut page: Home comes back from the full width (a pop starts it at -w/3);
 *  - shortcut to shortcut replaces the page, so Back returns to the tabs (a push stacked them).
 * Log tag YuR28Nav; NAV9_RESULT_<x> PASS; shots r28_nav_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR28NavMotionDeviceTest {
    @get:Rule(order = 0) val animations = AnimationsOnRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR28Nav", s)

    @After fun tearDown() { rule.mainClock.autoAdvance = true; runCatching { NavPrefs.reset(ctx) } }

    private fun settle() { rule.mainClock.autoAdvance = true; rule.waitForIdle(); SystemClock.sleep(900); rule.waitForIdle() }
    private fun width() = rule.activity.window.decorView.width.toFloat()

    /** x of the Home page now (null when Home is not composed). */
    // positionInRoot, not boundsInRoot: bounds are clipped to the window, so a page that has slid off to the left
    // reads as x=0 (run 46187225825: a and c "x/w=0.0" while b, sliding right, read 969).
    private fun homeX(): Float? = rule.onAllNodesWithTag("tab_pager", true).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.x

    /** Taps [tag] with the clock paused and returns Home's x after [ms] of the transition. */
    private fun tapAndSample(tag: String, ms: Long): Float? {
        rule.waitForIdle()
        // r31 §4: custom links may sit in the sideways-scrolling part of the bar.
        runCatching { rule.onNodeWithTag(tag, true).performScrollTo(); rule.waitForIdle() }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(tag, true).performClick()
        rule.mainClock.advanceTimeByFrame() // the frame that starts the transition
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
        val x = homeX()
        rule.mainClock.autoAdvance = true
        return x
    }

    private fun setUpBar(vararg s: NavPrefs.Shortcut) {
        assumeFalse("phone bar only (TV uses the side rail)", Edition.isTv)
        NavPrefs.reset(ctx)
        s.forEach { NavPrefs.setShortcut(ctx, it, true) }
    }

    @Test fun a_shortcutOnTheRightSlidesHomeFullyLeft() {
        setUpBar(NavPrefs.Shortcut.DOWNLOADS)
        FirstRun.toTabs(rule); settle()
        val w = width()
        val x = tapAndSample("nav_shortcut_downloads", 200)
        log("NAV9 a home x=$x w=$w ratio=${x?.div(w)}")
        settle(); FirstRun.shot("r28_nav_a_downloads")
        assertTrue("Home is still on screen mid-move (x=$x)", x != null)
        assertTrue("Home slides the full width left like a tab, not a sub-page drift (x/w=${x!! / w})", x / w < -0.5f)
        log("NAV9_RESULT_A PASS")
    }

    @Test fun b_shortcutOnTheLeftSlidesHomeRight() {
        // r31: Reading is the fixed link left of Library.
        setUpBar()
        FirstRun.toTabs(rule)
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        val w = width()
        val x = tapAndSample("nav_tab_reading", 200)
        log("NAV9 b home x=$x w=$w order=${NavPrefs.config.value.routes}")
        settle(); FirstRun.shot("r28_nav_b_reading_left")
        assertTrue("Home is still on screen mid-move (x=$x)", x != null)
        assertTrue("an item left of the current tab comes in from the left, Home leaves right (x/w=${x!! / w})", x / w > 0.5f)
        log("NAV9_RESULT_B PASS")
    }

    @Test fun c_homeFromAShortcutComesBackFromTheSide() {
        setUpBar(NavPrefs.Shortcut.DOWNLOADS)
        FirstRun.toTabs(rule)
        FirstRun.clickTag(rule, "nav_shortcut_downloads"); settle()
        val w = width()
        val x = tapAndSample("nav_tab_yumix", 60)
        log("NAV9 c home x=$x w=$w")
        settle(); FirstRun.shot("r28_nav_c_home_back")
        assertTrue("Home is composed as it comes back (x=$x)", x != null)
        assertTrue("Home comes back from the full width like a tab, not from a third (x/w=${x!! / w})", x / w < -0.45f)
        log("NAV9_RESULT_C PASS")
    }

    @Test fun d_shortcutToShortcutReplacesThePage() {
        setUpBar(NavPrefs.Shortcut.DOWNLOADS)
        FirstRun.toTabs(rule)
        FirstRun.clickTag(rule, "nav_shortcut_downloads"); settle()
        FirstRun.clickTag(rule, "nav_tab_settings"); settle()
        androidx.test.espresso.Espresso.pressBackUnconditionally(); settle()
        val x = homeX()
        log("NAV9 d after Back home x=$x")
        FirstRun.shot("r28_nav_d_back")
        assertTrue("Back from a bar page returns to the tabs, like a tab (home x=$x)", x != null && kotlin.math.abs(x) < 2f)
        log("NAV9_RESULT_D PASS")
    }
}
