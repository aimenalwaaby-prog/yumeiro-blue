/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.screens.online.DetailLaunch
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33 item 31 in the real app: a tap on a Yumix card opens Stream Details from that card (the page's origin is
 * the tapped point), Back folds it into the same point and Yumix is there. Log tag YuR33Launch.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33LaunchDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_launch_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    @Test fun a_yumixCardOpensDetailsFromTheCard() {
        FirstRun.toTabs(rule); rule.waitForIdle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); rule.waitForIdle()
        wait("Yumix hero card", 180_000) { has("online_hero_card") }
        SystemClock.sleep(2_000); rule.waitForIdle()
        val card = rule.onAllNodesWithTag("online_hero_card", true)[0].getBoundsInRoot()
        val rootW = rule.onAllNodes(androidx.compose.ui.test.isRoot(), true)[0].getBoundsInRoot().right
        val rootH = rule.onAllNodes(androidx.compose.ui.test.isRoot(), true)[0].getBoundsInRoot().bottom
        if (Edition.isTv) {
            // TV: the person presses OK on the focused hero strip (the D-pad path), not a touch.
            val strip = rule.onAllNodesWithTag("online_hero_strip", true)[0]
            strip.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus); rule.waitForIdle()
            @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
            strip.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        } else FirstRun.clickTag(rule, "online_hero_card")
        wait("Stream Details", 60_000) { has("online_detail_hero") }
        val o = DetailLaunch.origin
        val fx = (card.left + card.right) / 2f / rootW; val fy = (card.top + card.bottom) / 2f / rootH
        val ok = o != null && kotlin.math.abs(o.pivotFractionX - fx) < 0.2f && kotlin.math.abs(o.pivotFractionY - fy) < 0.2f
        Log.i("YuR33Launch", "R33LAUNCH_RESULT_A ${if (ok) "PASS" else "FAIL"} origin=$o card=($fx,$fy)")
        FirstRun.shot("r33_launch_a_details")
        assertTrue("the page opened from the tapped card: origin=$o card=($fx,$fy)", ok)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        wait("Yumix again") { has("online_home") && !has("online_detail_hero") }
    }
}

/** The motion itself on the device clock: grows out of the origin, lands full screen, folds back into it. */
@RunWith(AndroidJUnit4::class)
class GroupR33LaunchMotionDeviceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun b_growsFromTheOriginAndFoldsBack() {
        val from = TransformOrigin(0.25f, 0.8f)
        var shown by mutableStateOf(false)
        rule.setContent {
            Box(Modifier.fillMaxSize().testTag("stage")) {
                AnimatedVisibility(shown, enter = DetailLaunch.open(false, from), exit = DetailLaunch.close(false, from)) {
                    Box(Modifier.fillMaxSize().background(Color.DarkGray).testTag("page"))
                }
            }
        }
        rule.waitForIdle()
        val stage = rule.onNodeWithTag("stage").getBoundsInRoot()
        fun w(d: Dp) = d.value
        rule.mainClock.autoAdvance = false
        shown = true
        rule.mainClock.advanceTimeBy(96)
        val early = rule.onNodeWithTag("page", true).getBoundsInRoot()
        rule.mainClock.advanceTimeBy(1_000)
        val full = rule.onNodeWithTag("page", true).getBoundsInRoot()
        shown = false
        rule.mainClock.advanceTimeBy(200)
        val closing = rule.onNodeWithTag("page", true).getBoundsInRoot()
        val sw = w(stage.right - stage.left); val sh = w(stage.bottom - stage.top)
        val earlyW = w(early.right - early.left); val earlyCx = w(early.left + early.right) / 2f; val earlyCy = w(early.top + early.bottom) / 2f
        val grows = earlyW < sw * 0.8f && earlyCx < sw / 2f && earlyCy > sh / 2f
        val lands = kotlin.math.abs(w(full.right - full.left) - sw) < 2f
        val folds = w(closing.right - closing.left) < sw * 0.9f && w(closing.left + closing.right) / 2f < sw / 2f
        Log.i("YuR33Launch", "R33LAUNCH_RESULT_B ${if (grows && lands && folds) "PASS" else "FAIL"} early=$early full=$full closing=$closing stage=$stage")
        assertTrue("grows from the tapped point: $early in $stage", grows)
        assertTrue("lands full screen: $full", lands)
        assertTrue("folds back into the point: $closing", folds)
    }
}
