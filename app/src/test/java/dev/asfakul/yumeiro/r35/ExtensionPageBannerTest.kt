/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r35

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.screens.online.HuePage
import dev.asfakul.yumeiro.ui.screens.online.YumixHeader
import dev.asfakul.yumeiro.ui.screens.online.YumixHeaderFollows
import dev.asfakul.yumeiro.ui.screens.online.hueBanner
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R35 items 4/5: an extension's own page opens with the cover-flow banner and hides the header on scroll. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ExtensionPageBannerTest {
    @get:Rule val rule = createComposeRule()

    private fun item(row: String, i: Int) = OnlineItem("$row $i", "https://ext.test/$row/$i", "Ext", "https://ext.test/p/$row$i.jpg")
    private val rows = listOf(
        OnlineRow("Ext", "Trending", (1..12).map { item("t", it) }),
        OnlineRow("Ext", "Latest Episodes", (1..12).map { item("l", it) }),
        OnlineRow("Ext", "Movies", (1..12).map { item("m", it) }),
    )

    @Test fun bannerHasFiveSlidesWithNewEpisodes() {
        val (slides, newKeys) = hueBanner(rows)
        assertEquals(5, slides.size)
        assertEquals(slides.size, slides.map { it.key }.toSet().size)
        assertTrue("latest episodes are mixed in", newKeys.isNotEmpty() && newKeys.all { k -> slides.any { it.key == k } })
        assertTrue("no banner without rows", hueBanner(emptyList()).first.isEmpty())
    }

    @Test fun pageShowsBannerAndHidesHeaderOnScroll() {
        YumixHeader.reset()
        rule.setContent {
            MTPlayerTheme {
                val state = rememberLazyListState()
                YumixHeaderFollows(state)
                HuePage(name = "Ext", api = null, rows = rows, loading = false, error = null, listState = state, strip = {},
                    onSearch = {}, onRetry = {}, openItem = {}, openInfo = {}, topPad = 64.dp)
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("hue_banner", true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("online_home_list").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue("header hides once the page scrolls down", YumixHeader.hidden.value)
    }
}
