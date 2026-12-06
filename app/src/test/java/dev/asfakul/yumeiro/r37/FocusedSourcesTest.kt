/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.Color
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.ui.screens.online.ExtensionFallbackCard
import dev.asfakul.yumeiro.ui.screens.watch.ShowSimilarSources
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r37 item 24: a title opened from one extension in "Show videos from" keeps to that extension's sources. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusedSourcesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val detail = OnlineDetail(
        "Aniketo", "https://example.invalid/t/1", "Title", OnlineKind.ANIME, "Anime", null, null, emptyMap(),
        null, null, emptyList(), null, null, null, null, emptyMap(), emptyMap(), emptyList(),
    )
    private fun link(name: String, via: String? = null) = OnlineLink(name, name, "https://example.invalid/$name.m3u8", null, 1080, true, false, emptyMap(), via = via)
    private fun state() = OnlineSession.State("Aniketo", detail, "sub", emptyList(), -1)

    @Test fun onlyASingleInstalledPickedExtensionFocuses() {
        assertTrue(OnlineSession.focusedOn("Aniketo", "Aniketo", ownInstalled = true))
        assertFalse("all extensions selected (no single pick)", OnlineSession.focusedOn("Aniketo", null, ownInstalled = true))
        assertFalse("another extension is picked", OnlineSession.focusedOn("Aniketo", "Other", ownInstalled = true))
        assertFalse("the title's extension is not installed", OnlineSession.focusedOn("Aniketo", "Aniketo", ownInstalled = false))
    }

    @Test fun similarSourcesAreOfferedOnlyAfterTheOwnExtensionFinished() {
        val held = listOf(link("b", via = "Other"))
        assertFalse(state().copy(focused = true, held = held, ownDone = false).canShowSimilar)
        assertTrue(state().copy(focused = true, held = held, ownDone = true).canShowSimilar)
        assertFalse("not focused: every source is shown already", state().copy(focused = false, held = held, ownDone = true).canShowSimilar)
        assertFalse("nothing waiting", state().copy(focused = true, held = emptyList(), ownDone = true).canShowSimilar)
        assertFalse("the fallback card is up instead", state().copy(focused = true, held = held, ownDone = true, fallback = true).canShowSimilar)
    }

    @Test fun showSimilarButtonCountsAndClicks() {
        var clicks = 0
        rule.setContent { MTPlayerTheme { ShowSimilarSources(3, Color.Green, Color.White, { clicks++ }) } }
        rule.onNodeWithText("Show similar sources (3)").assertIsDisplayed()
        rule.onNodeWithTag("sources_show_similar").performClick()
        assertEquals(1, clicks)
    }

    @Test fun fallbackCardTellsTheUserAndOffersContinue() {
        rule.mainClock.autoAdvance = false
        rule.setContent { MTPlayerTheme { ExtensionFallbackCard(state().copy(focused = true, ownDone = true, fallback = true, held = listOf(link("b", via = "Other"))), compact = false) } }
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("No source found from this extension, but Yumeiro has sources ready for you").assertIsDisplayed()
        rule.onNodeWithTag("extension_fallback_continue").assertIsDisplayed()
        rule.onNodeWithText("Continue (4)").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(1_100)
        rule.onNodeWithText("Continue (3)").assertIsDisplayed()
    }
}
