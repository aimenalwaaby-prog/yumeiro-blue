/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33b (owner, 4 Dec): the cards in the Yumix playing-card hand open the same page as their section's "See all"
 * (Genres → All genres, Streaming service → All services, Discover → the Discover page) instead of scrolling the
 * feed to the section; Back returns to Yumix. Real app, real catalog. Log tag YuR33DeckPages.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33DeckPagesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_deckpages_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private fun tapCard(card: String) {
        FirstRun.scrollTo(rule, "yumix_deck"); rule.waitForIdle()
        wait("deck") { has("yumix_deck") }
        runCatching { rule.onAllNodesWithTag("yumix_deck", true)[0].performScrollToNode(hasTestTag("yumix_deck_$card")) }
        rule.waitForIdle()
        wait("card $card") { has("yumix_deck_$card") }
        rule.onAllNodesWithTag("yumix_deck_$card", true)[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun back() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        wait("Yumix again") { has("online_home") && has("yumix_deck") }
        SystemClock.sleep(600); rule.waitForIdle()
    }

    @Test fun a_deckCardsOpenTheirSeeAllPages() {
        FirstRun.toTabs(rule); rule.waitForIdle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); rule.waitForIdle()
        // A fresh install starts with the Yumeiro extension off (item 35): turn it on like a person would.
        runCatching { rule.waitUntil(20_000) { has("yumix_needs_yumeiro") || has("online_hero") || has("online_home_list") } }
        if (has("yumix_needs_yumeiro")) FirstRun.clickTag(rule, "yumix_needs_yumeiro_primary")
        wait("Yumix deck", 180_000) { FirstRun.scrollTo(rule, "yumix_deck"); has("yumix_deck") }
        for ((card, page) in listOf("genres" to "genres_page", "services" to "services_page", "discover" to "discover_page")) {
            tapCard(card)
            val opened = runCatching { rule.waitUntil(20_000) { has(page) }; true }.getOrDefault(false)
            Log.i("YuR33DeckPages", "R33DECKPAGES_RESULT_$card ${if (opened) "PASS" else "FAIL"} page=$page")
            if (opened) FirstRun.shot("r33_deckpages_$card")
            assertTrue("the $card card opens $page · ${FirstRun.onScreen(rule)}", opened)
            back()
        }
    }
}
