/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.components.YU_SHEET_TAG
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §2 in the real app: a popup (the profile PIN pad, a real flow: Settings > Profiles > a locked profile)
 * opens as the Yumeiro bottom sheet anchored to the bottom edge, and closes by Back, by a tap on the scrim and
 * by a swipe down. Messages use the one app toast at the bottom. TV: the same sheet, closed by Back.
 * Log tag YuR31Sheet; R31SHEET_RESULT_<x> PASS; shots r31_sheet_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31SheetDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var added: String? = null
    private fun log(s: String) = Log.i("YuR31Sheet", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_sheet_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun bounds(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInWindow

    @After fun tearDown() { added?.let { runCatching { Profiles.remove(ctx, it) } } }

    /** Opens the PIN pad of a locked profile and waits for it. */
    private fun openPinPad() {
        if (added == null) {
            val p = Profiles.add(ctx, "R31 sheet", AccentTone.entries.first()); added = p.id
            assertTrue("PIN set", Profiles.setPin(ctx, p.id, "4826"))
        }
        val id = added!!
        if (!has("profiles_settings")) {
            FirstRun.toTabs(rule)
            if (!Edition.isTv) FirstRun.touchMode()
            FirstRun.tapVisible(rule, if (Edition.isTv) "tv_nav_settings" else "nav_tab_settings")
            wait("Settings") { has("settings_home") }
            FirstRun.scrollTo(rule, "settings_cat_profiles")
            FirstRun.tapVisible(rule, "settings_cat_profiles")
            wait("Profiles page") { has("profiles_settings") }
        }
        FirstRun.scrollTo(rule, "profile_row_$id")
        repeat(3) { if (!has("pin_pad")) { FirstRun.tapVisible(rule, "profile_row_$id"); runCatching { rule.waitUntil(5_000) { has("pin_pad") } } } }
        wait("PIN pad") { has("pin_pad") }
        settle()
    }

    @Test fun a_popupIsTheBottomSheet() {
        openPinPad()
        wait("the PIN pad sits in the Yumeiro sheet") { has(YU_SHEET_TAG) }
        // The sheet node reports its bounds before Material's slide-up offset (run 46698730459: sheet 0..1400,
        // pad 1064..2337 on a 2400 screen), so the visible top is read from the content, and "inside" is the
        // semantics tree: the pad must be a child of the sheet.
        val inside = rule.onAllNodes(hasTestTag("pin_pad") and hasAnyAncestor(hasTestTag(YU_SHEET_TAG)), true)
            .fetchSemanticsNodes().isNotEmpty()
        val pad = bounds("pin_pad")
        val h = ctx.resources.displayMetrics.heightPixels
        log("R31SHEET a pad=$pad screenH=$h inside=$inside")
        assertTrue("pad inside the sheet", inside)
        assertTrue("sheet reaches the bottom edge (pad bottom=${pad.bottom}, h=$h)", pad.bottom >= h * 0.85f)
        assertTrue("sheet rises from the bottom, not a centred card (top=${pad.top})", pad.top > h * 0.05f)
        FirstRun.shot("r31_sheet_a_pin_sheet")
        log("R31SHEET_RESULT_A PASS")
    }

    @Test fun b_backClosesTheSheet() {
        openPinPad()
        FirstRun.shell("input keyevent 4")
        wait("Back closes the sheet", 8_000) { !has("pin_pad") && !has(YU_SHEET_TAG) }
        assertTrue("still on the Profiles page after Back", has("profiles_settings"))
        log("R31SHEET_RESULT_B PASS")
    }

    @Test fun c_tapOnScrimClosesTheSheet() {
        assumeFalse("TV has no touch", Edition.isTv)
        openPinPad()
        val top = bounds("pin_pad").top // visible sheet top (see a)
        val w = ctx.resources.displayMetrics.widthPixels
        FirstRun.shell("input tap ${w / 2} ${(top / 2).toInt().coerceAtLeast(200)}")
        wait("a tap on the scrim closes the sheet", 8_000) { !has(YU_SHEET_TAG) }
        log("R31SHEET_RESULT_C PASS")
    }

    @Test fun d_swipeDownClosesTheSheet() {
        assumeFalse("TV has no touch", Edition.isTv)
        openPinPad()
        val top = bounds("pin_pad").top // visible sheet top (see a)
        val w = ctx.resources.displayMetrics.widthPixels
        val h = ctx.resources.displayMetrics.heightPixels
        // Drag from the handle area straight down, quickly (a fling), like a thumb.
        FirstRun.shell("input swipe ${w / 2} ${(top - 10).toInt()} ${w / 2} ${h - 10} 180")
        wait("a swipe down closes the sheet", 8_000) { !has(YU_SHEET_TAG) }
        log("R31SHEET_RESULT_D PASS")
    }

    @Test fun e_oneToastAtTheBottom() {
        FirstRun.toTabs(rule); settle()
        AppMessages.show(ctx, "r31 sheet check message")
        wait("the app message shows", 6_000) { has("app_message") }
        val m = bounds("app_message")
        val h = ctx.resources.displayMetrics.heightPixels
        log("R31SHEET e toast=$m h=$h")
        assertTrue("messages sit in the lower half", m.top > h / 2f)
        FirstRun.shot("r31_sheet_e_toast")
        log("R31SHEET_RESULT_E PASS")
    }
}
