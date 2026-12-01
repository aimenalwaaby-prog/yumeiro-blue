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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §6 (group D) in the real app: one Music page with no online/device/mix menu (online it is the Mix), and the
 * Audio tool in Yumeiro Space opens the device music; Back returns to the Mix. Log tag YuR31Music;
 * R31MUSIC_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31MusicDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private fun log(s: String) = Log.i("YuR31Music", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_music_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun title(): String = runCatching {
        rule.onAllNodesWithTag("music_title", false).fetchSemanticsNodes().first().config
            .getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
    }.getOrDefault("")
    private fun openMusic() {
        FirstRun.toTabs(rule); settle()
        org.junit.Assume.assumeTrue("needs a connection", dev.asfakul.yumeiro.network.Connectivity.online.value)
        FirstRun.clickTag(rule, "nav_tab_music"); settle()
        wait("the Mix", 30_000) { has("music_mix") && title() == "Music" }
    }

    @Test fun a_oneMusicPageWithNoSourceMenu() {
        openMusic()
        assertFalse("no source menu on the title", has("music_source_switch"))
        runCatching { FirstRun.clickTag(rule, "music_title", 5_000) }; settle()
        assertFalse("tapping the title opens no menu", has("music_source_menu"))
        assertTrue("the Mix stays", has("music_mix"))
        FirstRun.shot("r31_music_a_mix")
        log("R31MUSIC_RESULT_A PASS")
    }

    @Test fun b_audioToolOpensDeviceMusicAndBackReturnsToTheMix() {
        openMusic()
        FirstRun.clickTag(rule, "quick_card_audio"); settle(1_500)
        wait("the device music", 20_000) { has("music_screen_root") && "On device" in title() }
        FirstRun.shot("r31_music_b_device")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle(1_200)
        wait("back to the Mix", 20_000) { has("music_mix") && title() == "Music" }
        log("R31MUSIC_RESULT_B PASS")
    }
}
