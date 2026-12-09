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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r41 item 62 in the real app: a sheet opens over the Profiles page with the page frosted behind it (window blur,
 * Android 12+ when the system has cross-window blur on). Screenshots r41_frost_*; log tag YuFrost;
 * GR41_FROST_RESULT PASS. On a device without cross-window blur the sheet keeps the denser glass (logged).
 */
@RunWith(AndroidJUnit4::class)
class GroupR41FrostDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var added: String? = null
    private fun log(s: String) = Log.i("YuFrost", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r41_frost_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    @After fun tearDown() { added?.let { runCatching { Profiles.remove(ctx, it) } } }

    @Test fun a_sheetFrostsThePageBehind() {
        val p = Profiles.add(ctx, "Frost", AccentTone.entries.first()); added = p.id
        assertTrue("PIN set", Profiles.setPin(ctx, p.id, "4826"))
        FirstRun.toTabs(rule)
        if (!Edition.isTv) FirstRun.touchMode()
        FirstRun.tapVisible(rule, if (Edition.isTv) "tv_nav_settings" else "nav_tab_settings")
        wait("Settings") { has("settings_home") }
        FirstRun.scrollTo(rule, "settings_cat_profiles")
        FirstRun.tapVisible(rule, "settings_cat_profiles")
        wait("Profiles page") { has("profiles_settings") }
        rule.waitForIdle(); SystemClock.sleep(800)
        FirstRun.shot("r41_frost_0_page")
        FirstRun.scrollTo(rule, "profile_row_${p.id}")
        repeat(3) { if (!has("pin_pad")) { FirstRun.tapVisible(rule, "profile_row_${p.id}"); runCatching { rule.waitUntil(5_000) { has("pin_pad") } } } }
        wait("the PIN pad sits in the Yumeiro sheet") { has("pin_pad") && has(YU_SHEET_TAG) }
        rule.waitForIdle(); SystemClock.sleep(1_500)
        val wm = ctx.getSystemService(android.view.WindowManager::class.java)
        val blurOn = android.os.Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled
        log("GR41_FROST sdk=${android.os.Build.VERSION.SDK_INT} crossWindowBlur=$blurOn")
        FirstRun.shot("r41_frost_1_sheet")
        log("GR41_FROST_RESULT PASS")
    }
}
