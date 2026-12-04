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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.components.YU_SHEET_TAG
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r32 item 19 in the real app: an open sheet draws no stray lines over the page behind it. The sheet's
 * glass rim used to stay at the top of the screen (Material offsets the sheet after the caller's
 * modifier), leaving two long vertical lines down both screen edges above the sheet. The screen is read
 * from a real screenshot: the edge columns above the sheet must match the columns just inside them.
 * Log tag YuR32Modal; R32MODAL_RESULT_<x> PASS; shots r32_modal_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR32ModalDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var added: String? = null
    private fun log(s: String) = Log.i("YuR32Modal", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r32_modal_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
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

    /** Mean brightness gap between column [x] and column [ref] over rows [y0, y1). */
    private fun columnGap(bmp: android.graphics.Bitmap, x: Int, ref: Int, y0: Int, y1: Int): Double {
        var sum = 0.0; var n = 0
        for (y in y0 until y1 step 2) {
            val a = bmp.getPixel(x, y); val b = bmp.getPixel(ref, y)
            fun l(c: Int) = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / 3.0
            sum += kotlin.math.abs(l(a) - l(b)); n++
        }
        return if (n == 0) 0.0 else sum / n
    }

    @Test fun a_noStrayLinesAboveTheSheet() {
        openPinPad()
        wait("the PIN pad sits in the Yumeiro sheet") { has(YU_SHEET_TAG) }
        settle(1_200)
        val pad = bounds("pin_pad")
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        assertTrue("screenshot", shot != null)
        val bmp = shot!!
        val w = bmp.width; val h = bmp.height
        // Between the status bar and well above the sheet (its title sits above the pad).
        val y0 = (h * 0.08f).toInt(); val y1 = minOf((pad.top - h * 0.12f).toInt(), (h * 0.45f).toInt())
        assertTrue("room above the sheet (pad top ${pad.top}, h $h)", y1 - y0 > h * 0.05f)
        val d = ctx.resources.displayMetrics.density
        val edge = (d * 0.5f).toInt().coerceAtLeast(1); val inner = (d * 6).toInt()
        // The sheet's sides (wide screens centre a narrower sheet); its node has the right x even before the slide.
        val sheet = bounds(YU_SHEET_TAG)
        val sl = sheet.left.toInt().coerceIn(0, w - 1); val sr = (sheet.right.toInt() - 1).coerceIn(0, w - 1)
        val left = columnGap(bmp, (sl + edge).coerceAtMost(w - 1), (sl + inner).coerceAtMost(w - 1), y0, y1)
        val right = columnGap(bmp, (sr - edge).coerceAtLeast(0), (sr - inner).coerceAtLeast(0), y0, y1)
        FirstRun.shot("r32_modal_a_sheet")
        log("R32MODAL a sheet=$sheet w=$w h=$h rows=$y0..$y1 pad=$pad leftGap=$left rightGap=$right")
        assertTrue("no vertical line down the left edge above the sheet (gap $left)", left < 3.0)
        assertTrue("no vertical line down the right edge above the sheet (gap $right)", right < 3.0)
        log("R32MODAL_RESULT_A PASS")
    }
}
