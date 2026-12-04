/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.intel.TasteSignals
import dev.asfakul.yumeiro.intel.MediaCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 13: finishing a title (the player reports the last part at 90 %+) opens "How was it?" once as a modal
 * after the player has closed; the choice is saved, and finishing again never asks a second time.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28RateDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR28Rate", s)
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    @Test fun a_finishingATitleAsksHowItWasOnce() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        FirstRun.toTabs(rule)
        rule.waitUntil(30_000) { FirstRun.hasNav(rule, "nav_tab_yumix") }
        val key = "test:rate:" + System.currentTimeMillis()
        val ref = TasteSignals.Ref(key, MediaCategory.ANIME, "Solo Leveling", year = 2024)
        // Watched to the end: the film-style title (no episode data) is complete.
        TasteSignals.played(ctx, ref, null, 23 * 60_000L, 24 * 60_000L)
        val asked = runCatching { rule.waitUntil(15_000) { count("taste_feedback_sheet") > 0 }; true }.getOrDefault(false)
        FirstRun.shot("gr28rate_sheet")
        log("GR28_RATE asked=$asked screen=${FirstRun.onScreen(rule)}")
        assertTrue("no \"How was it?\" after finishing · ${FirstRun.onScreen(rule)}", asked)
        assertTrue(rule.onAllNodesWithText("You finished Solo Leveling", substring = true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("taste_fb_loved", true).performClick()
        rule.waitUntil(10_000) { count("taste_feedback_sheet") == 0 }
        rule.waitUntil(10_000) { TasteSignals.get(ctx, key)?.feedback == TasteSignals.Feedback.LOVED }
        assertEquals(TasteSignals.Feedback.LOVED, TasteSignals.get(ctx, key)?.feedback)
        // Second finish of another title, dismissed: counts as asked, never re-asked.
        val key2 = "$key:b"
        val ref2 = TasteSignals.Ref(key2, MediaCategory.ANIME, "Demon Slayer", year = 2019)
        TasteSignals.played(ctx, ref2, null, 23 * 60_000L, 24 * 60_000L)
        rule.waitUntil(15_000) { count("taste_feedback_sheet") > 0 }
        androidx.test.espresso.Espresso.pressBack()
        rule.waitUntil(10_000) { count("taste_feedback_sheet") == 0 }
        rule.waitUntil(10_000) { (TasteSignals.get(ctx, key2)?.promptedAt ?: 0L) > 0L }
        TasteSignals.played(ctx, ref2, null, 24 * 60_000L, 24 * 60_000L)
        rule.mainClock.advanceTimeBy(1500); Thread.sleep(1500); rule.waitForIdle()
        assertEquals("asked again after Not now", 0, count("taste_feedback_sheet"))
        log("GR28_RATE_RESULT PASS")
    }
}
