/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.screens.online.HuePage
import dev.asfakul.yumeiro.ui.screens.online.YumixHeader
import dev.asfakul.yumeiro.ui.screens.online.YumixHeaderFollows
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** R35 items 4/5 on a device: an extension's own page opens with the cover-flow banner and the header hides on scroll. */
@RunWith(AndroidJUnit4::class)
class GroupR35ExtensionPageDeviceTest {
    @get:Rule val compose = createComposeRule()

    // The banner only takes titles with art (heroPicks), like Yumix's; the first r35 draft had none, so it could never pass.
    private fun item(row: String, i: Int) = OnlineItem("$row $i", "https://ext.test/$row/$i", "Ext", "https://ext.test/p/$row-$i.jpg")
    private val rows = listOf("Trending", "Latest Episodes", "Movies", "Series").map { t ->
        OnlineRow("Ext", t, (1..12).map { item(t, it) })
    }

    @Test fun extensionPageHasBannerAndHeaderHidesOnScroll() {
        YumixHeader.reset()
        compose.setContent {
            MTPlayerTheme {
                val state = rememberLazyListState()
                YumixHeaderFollows(state)
                HuePage(name = "Ext", api = null, rows = rows, loading = false, error = null, listState = state, strip = {},
                    onSearch = {}, onRetry = {}, openItem = {}, openInfo = {}, topPad = 64.dp)
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("hue_banner", true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("online_home_list").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue("header hides once the extension page scrolls down", YumixHeader.hidden.value)
    }
}
