/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/**
 * r33 items 34 and 35 in the real app, from the state of a fresh install (no saved choice): the Yumeiro extension is
 * off, so Yumix asks to turn it on; Turn on brings the feed; background play for video is off. Log tag YuR33Def;
 * R33DEF_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33DefaultsDeviceTest {
    /** Removes the saved choices (device-check.sh seeds "on" for the older tests) before the app starts. */
    class FreshChoices : TestRule {
        override fun apply(base: Statement, description: Description) = object : Statement() {
            override fun evaluate() {
                val ctx = InstrumentationRegistry.getInstrumentation().targetContext
                listOf("yumeiro_catalog", "yumeiro_drama", "yumeiro_classics", "yumeiro_anime").forEach {
                    ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().remove("enabled").commit()
                }
                ctx.getSharedPreferences("mt_player", Context.MODE_PRIVATE).edit().remove("background_play").commit()
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val fresh = FreshChoices()
    @get:Rule(order = 3) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR33Def", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_def_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    @Test fun freshInstallStartsWithYumeiroAndBackgroundPlayOff() {
        FirstRun.toTabs(rule); settle()
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        log("R33DEF install first=${pi.firstInstallTime} last=${pi.lastUpdateTime}")
        FirstRun.clickTag(rule, "nav_tab_yumix"); settle()
        wait("Yumix asks to turn the Yumeiro extension on", 60_000) { has("yumix_needs_yumeiro") }
        FirstRun.shot("r33_def_a_ask")
        val saved = ctx.getSharedPreferences("yumeiro_catalog", Context.MODE_PRIVATE)
        assertTrue("the choice is saved once", saved.contains("enabled"))
        assertFalse("saved as off", saved.getBoolean("enabled", true))
        assertFalse("background play for video is off", dev.asfakul.yumeiro.player.PlayerSettings.backgroundPlay.value)
        try {
            FirstRun.clickTag(rule, "yumix_needs_yumeiro_primary")
            wait("the feed after Turn on", 120_000) { !has("yumix_needs_yumeiro") && (has("online_hero") || has("online_home_list")) }
            FirstRun.shot("r33_def_a_on")
        } finally {
            dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
        }
        log("R33DEF_RESULT_A PASS")
    }
}
