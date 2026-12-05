/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r34 item 33: with 600 extensions installed every row of "Show videos from" spun "Loading…" next to its pin button:
 * an extension not fetched yet (outside the feed's working set or the mix) had no home, and no home meant Loading.
 * Only a fetch in progress spins now; the rest say "Tap to load" (picking one loads it).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ShowVideosFromManyTest {
    @get:Rule val rule = createComposeRule()

    @Test fun anExtensionNotFetchedYetIsNotLoading() {
        assertEquals(SourceStatus.Idle, yumixRowStatus(null, failed = false, needsSetup = false, loading = false, hasMainPage = true))
        assertEquals("no home page: search only", SourceStatus.Ready(0), yumixRowStatus(null, false, false, false, hasMainPage = false))
        assertEquals(SourceStatus.Loading, yumixRowStatus(null, false, false, loading = true, hasMainPage = true))
        assertEquals(SourceStatus.Ready(12), yumixRowStatus(12, false, false, false, true))
        assertEquals(SourceStatus.Failed, yumixRowStatus(null, failed = true, needsSetup = false, loading = false, hasMainPage = true))
    }

    @Test fun sixHundredExtensionsShowNoWallOfSpinners() {
        val names = (1..600).map { "Ext %03d".format(it) }
        // Three fetches in flight (the feed's slots), the rest not fetched yet.
        val live = names.take(3).toSet()
        rule.setContent {
            MTPlayerTheme {
                SourceFilterSheet(
                    names = names, selected = null,
                    status = { n -> yumixRowStatus(null, false, false, loading = n in live, hasMainPage = true) },
                    onPick = {}, onDismiss = {}, pins = listOf("Ext 600"), onTogglePin = {},
                )
            }
        }
        rule.waitForIdle()
        val spinning = rule.onAllNodesWithText("Loading…", useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("rows say Loading… without a fetch: $spinning", spinning <= live.size)
        assertTrue(rule.onAllNodesWithText("Tap to load", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }
}
