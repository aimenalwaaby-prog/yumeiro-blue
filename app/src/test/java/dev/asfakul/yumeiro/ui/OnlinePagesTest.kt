/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionMarket
import dev.asfakul.yumeiro.ui.screens.online.ExtensionsScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlineHomeScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class OnlinePagesTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @org.junit.After fun hubBackOn() { dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ApplicationProvider.getApplicationContext(), true) }

    @Before fun reset() {
        java.io.File(context.filesDir, "extensions").deleteRecursively()
        ExtensionManager.resetForTests(); ExtensionMarket.resetForTests()
    }

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(cond: () -> Boolean) = rule.waitUntil(10_000) { cond() }

    @Test fun onlineHomeWithoutSourcesShowsGetStarted() {
        // r31 §5: the Videos source switch is gone (Yumix, YouTube, Gallery and Live TV open from Yumeiro Space).
        // The built-in Yumeiro source is on by default; with its one switch off (OWN-13), a fresh install has no
        // sources and shows the get-started page.
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        var market = 0; var manage = 0
        rule.setContent {
            MTPlayerTheme {
                OnlineHomeScreen(onOpenSearch = {}, onOpenTitle = {}, onOpenExtensions = { manage++ }, onOpenMarket = { market++ })
            }
        }
        settle { has("online_empty") }
        rule.onNodeWithTag("online_empty_primary").performClick()
        rule.onNodeWithTag("online_empty_secondary").performClick()
        assertEquals(1, market); assertEquals(1, manage)
        dev.asfakul.yumeiro.sources.drama.YumeiroDrama.setEnabled(ctx, true)
        dev.asfakul.yumeiro.sources.classics.YumeiroClassics.setEnabled(ctx, true)
    }

    @Test fun extensionsPageShowsEmptyStateAndAddMenu() {
        var market = 0
        rule.setContent { MTPlayerTheme { ExtensionsScreen(onBack = {}, onOpenMarket = { market++ }) } }
        settle { has("extensions_empty") }
        // Robolectric's 320 dp screen: the header icons wrap to a second line (Z-HEADER), so the empty state can sit
        // below the 470 dp window. Use the button's click action instead of a touch at its position.
        rule.onNodeWithTag("extensions_empty_primary").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(1, market)
        rule.onNodeWithTag("extensions_add").performClick()
        settle { has("extensions_add_repo") }
        rule.onNodeWithTag("extensions_add_repo").performClick()
        settle { has("input_dialog_field") }
    }

    @Test fun unknownSourceShowsNotFound() {
        var back = 0
        rule.setContent { MTPlayerTheme { OnlineDetailScreen(api = "Missing", url = "https://x/1", onBack = { back++ }, onOpenTitle = {}, onOpenExtensions = {}) } }
        settle { has("online_detail_missing") }
        rule.onNodeWithTag("online_detail_missing_secondary").performClick()
        assertEquals(1, back)
    }
}
