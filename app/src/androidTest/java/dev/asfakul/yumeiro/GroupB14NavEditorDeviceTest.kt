/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B14 in the real app: Settings → Navigation bar is a reorderable list. Pin a shortcut with its
 * switch, move it with the arrow buttons (phone and TV), drag a row by its handle (phone), see the
 * real bar follow, and reset after the confirmation. Log tag YuGroupB14; GB14_RESULT_A PASS; shots gb14_*.
 */
@RunWith(AndroidJUnit4::class)
class GroupB14NavEditorDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuGroupB14", s)
    private val live = NavPrefs.SHORTCUT_PREFIX + "live"

    @After fun tearDown() { runCatching { NavPrefs.reset(ctx) } }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: String, ms: Long = 10_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { rule.waitForIdle(); if (ok()) return; SystemClock.sleep(100) }
        FirstRun.shot("gb14_timeout"); throw AssertionError("timed out: $what · routes=${NavPrefs.config.value.routes}")
    }
    private fun tap(tag: String) {
        val n = rule.onNodeWithTag(tag, true)
        runCatching { n.performScrollTo() }
        if (Edition.isTv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick()
        rule.waitForIdle()
    }
    private fun routes() = NavPrefs.config.value.routes

    @Test fun a_pinMoveDragReset() {
        // r36 B10: nothing is locked; every link (Yumix and Settings too) moves and switches off.
        val tg = NavPrefs.SHORTCUT_PREFIX + NavPrefs.Shortcut.TELEGRAM.id
        NavPrefs.reset(ctx)
        FirstRun.toTabs(rule)
        SettingsLaunch.request(SettingsCatalog.Category.NAVIGATION)
        FirstRun.clickTag(rule, "nav_tab_settings") // TV: the rail's Settings entry (FirstRun.navTag)
        waitFor("the editor") { has("nav_order_row_nav_tab_yumix") }
        FirstRun.shot("gb14_a_editor")
        assertTrue("Yumix and Settings move too", has("nav_order_down_nav_tab_yumix") && has("nav_order_up_nav_tab_settings"))
        assertTrue("Music can move", has("nav_order_down_nav_tab_music"))

        tap("nav_settings_shortcut_live")
        waitFor("Live on the bar") { live in routes() && has("nav_order_row_nav_shortcut_live") }
        tap("nav_settings_shortcut_telegram")
        waitFor("Telegram on the bar") { tg in routes() && has("nav_order_row_nav_shortcut_telegram") }
        fun mine() = routes().drop(4).dropLast(1)
        assertEquals("custom links sit before Settings", listOf(live, tg), mine())
        assertEquals("Settings stays last", (NavPrefs.SHORTCUT_PREFIX + "settings"), routes().last())
        tap("nav_order_up_nav_shortcut_telegram")
        waitFor("Telegram first of yours") { mine() == listOf(tg, live) }
        log("GB14 after arrows: ${routes()}")
        FirstRun.shot("gb14_a_moved")
        if (!Edition.isTv) {
            // Drag Live up one row by its handle.
            rule.onNodeWithTag("nav_order_handle_nav_shortcut_live", true).performScrollTo()
            rule.onNodeWithTag("nav_order_handle_nav_shortcut_live", true).performTouchInput {
                val row = 60.dp.toPx()
                down(center)
                repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, -row / 20f)) ; advanceEventTime(16) }
                up()
            }
            waitFor("Live dragged up") { mine() == listOf(live, tg) }
            log("GB14 after drag: ${routes()}")
            FirstRun.shot("gb14_a_dragged")
        }
        assertEquals("Yumix first", dev.asfakul.yumeiro.ui.navigation.Screen.Videos.route, routes().first())
        // r36 B10: Settings comes off the bar and back.
        val st = NavPrefs.SHORTCUT_PREFIX + "settings"
        tap("nav_settings_shortcut_settings")
        waitFor("Settings off the bar") { st !in routes() }
        tap("nav_settings_shortcut_settings")
        waitFor("Settings back") { routes().lastOrNull() == st }
        // Music off the bar, then back on from "More you can add".
        tap("nav_settings_tab_music")
        waitFor("Music off the bar") { dev.asfakul.yumeiro.ui.navigation.Screen.Music.route !in routes() && has("nav_more_row_nav_tab_music") }
        FirstRun.shot("gb14_a_music_off")
        tap("nav_settings_tab_music")
        waitFor("Music back") { dev.asfakul.yumeiro.ui.navigation.Screen.Music.route in routes() }

        tap("nav_settings_reset")
        waitFor("confirm") { has("nav_settings_reset_confirm") }
        FirstRun.shot("gb14_a_reset_confirm")
        tap("nav_settings_reset_confirm")
        waitFor("defaults") { routes() == NavPrefs.FIXED }
        log("GB14_RESULT_A PASS")
    }
}
