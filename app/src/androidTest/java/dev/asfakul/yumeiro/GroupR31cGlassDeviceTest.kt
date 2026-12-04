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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.components.YU_SHEET_TAG
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.TopNavPrefs
import dev.asfakul.yumeiro.ui.theme.LiquidGlass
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
 * r31 corrections group M in the real app: item 2 (the Yumix feed runs under the see-through dock, no solid
 * parent behind the bar; blur only where the device allows it), item 11 (modals open as the one sheet).
 * Log tag YuR31cM; R31CM_RESULT_<x> PASS; shots r31c_m_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31cGlassDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR31cM", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInRoot
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31c_m_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private val yumixTab get() = if (Edition.isTv) "tv_nav_tab_yumix" else "nav_tab_yumix"
    private fun openYumix() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, yumixTab); settle()
        wait("Yumix", 30_000) { has("online_home") }
    }

    @Before fun clean() { NavPrefs.reset(ctx); TopNavPrefs.reset(ctx) }

    /** Phone: the feed's list reaches below the top of the dock, so the feed shows through the glass bar. */
    @Test fun a_feedRunsUnderTheGlassDock() {
        assumeFalse("the TV layout has the rail, not a dock", Edition.isTv)
        openYumix()
        wait("feed list", 120_000) { has("online_home_list") }
        settle(1_500)
        rule.onNodeWithTag("online_home_list", true).performTouchInput { swipeUp() }; settle(1_200)
        val list = bounds("online_home_list"); val tab = bounds("nav_tab_yumix")
        log("R31cM a listBottom=${list.bottom} dockTabTop=${tab.top}")
        assertTrue("the feed runs under the dock (list ${list.bottom} vs dock ${tab.top})", list.bottom > tab.bottom)
        FirstRun.shot("r31c_m_a_feed_under_dock")
        log("R31CM_RESULT_A PASS")
    }

    /** Blur is on exactly where it is allowed (Android 12+, not low-RAM); everywhere else the denser fill. */
    @Test fun b_blurFollowsTheDevice() {
        val allowed = LiquidGlass.blurAllowed(ctx)
        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        assertEquals(android.os.Build.VERSION.SDK_INT >= 31 && !am.isLowRamDevice, allowed)
        log("R31cM b sdk=${android.os.Build.VERSION.SDK_INT} lowRam=${am.isLowRamDevice} blur=$allowed")
        openYumix(); settle(1_500)
        FirstRun.shot("r31c_m_b_chrome")
        log("R31CM_RESULT_B PASS")
    }

    /** A modal from the top bar opens as the one glass sheet. */
    @Test fun c_modalOpensAsTheOneSheet() {
        // The Yumix source picker only shows with 2+ pickable sources (clean emulator: Yumeiro only, run 46906601458),
        // so use a popup every install has: a locked profile's PIN pad.
        val p = Profiles.add(ctx, "R31c glass", AccentTone.entries.first())
        try {
            assertTrue("PIN set", Profiles.setPin(ctx, p.id, "4826"))
            FirstRun.toTabs(rule)
            if (!Edition.isTv) FirstRun.touchMode()
            FirstRun.tapVisible(rule, if (Edition.isTv) "tv_nav_settings" else "nav_tab_settings")
            wait("Settings") { has("settings_home") }
            FirstRun.scrollTo(rule, "settings_cat_profiles")
            FirstRun.tapVisible(rule, "settings_cat_profiles")
            wait("Profiles page") { has("profiles_settings") }
            FirstRun.scrollTo(rule, "profile_row_${p.id}")
            repeat(3) { if (!has("pin_pad")) { FirstRun.tapVisible(rule, "profile_row_${p.id}"); runCatching { rule.waitUntil(5_000) { has("pin_pad") } } } }
            wait("the one sheet") { has(YU_SHEET_TAG) && has("pin_pad") }
            settle()
            FirstRun.shot("r31c_m_c_sheet")
            log("R31CM_RESULT_C PASS")
        } finally {
            runCatching { Profiles.remove(ctx, p.id) }
        }
    }
}
