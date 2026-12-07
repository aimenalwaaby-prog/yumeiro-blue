/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.components.AtLeastColumns
import dev.asfakul.yumeiro.ui.screens.sites.TG_TILE_MIN
import dev.asfakul.yumeiro.ui.screens.sites.qualityHeight
import dev.asfakul.yumeiro.ui.screens.sites.tileBadges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 27: Telegram tiles named a 1920x764 widescreen film "764p" (its title said 1080p), and some phones
 * showed one video per row. Quality now follows the 16:9 frame the video fills; the grid keeps at least two columns.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TelegramGridQualityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun video(w: Int, h: Int) = TgVideo(1L, 2L, 3, "Film.1080p.mkv", "video/mp4", 1L, 7200, w, h, 0L, "", 0, false)

    @Test fun widescreenAndPortraitGetTheirRealQuality() {
        assertEquals(1080, qualityHeight(1920, 764))
        assertEquals(1080, qualityHeight(1920, 800))
        assertEquals(1080, qualityHeight(1920, 1080))
        assertEquals(1080, qualityHeight(1080, 1920))
        assertEquals(720, qualityHeight(1280, 536))
        assertEquals(2160, qualityHeight(3840, 1600))
        assertEquals(1080, qualityHeight(1440, 1080))
        assertEquals(0, qualityHeight(0, 0))
        assertEquals("2:00:00 · 1080p", tileBadges(video(1920, 764)))
    }

    @Test fun columnMathNeverDropsBelowTwo() {
        // 360 dp phone at 2.75x after 16 dp padding each side = 902 px, 12 dp gap = 33 px, tile min 168 dp = 462 px.
        val s = AtLeastColumns.sizes(902, 33, 462, 2)
        assertEquals(2, s.size)
        assertEquals(902 - 33, s.sum())
        assertEquals(4, AtLeastColumns.sizes(4 * 462 + 3 * 33, 33, 462, 2).size)
    }

    @Test fun narrowPhoneShowsTwoTilesPerRow() {
        rule.setContent {
            Box(Modifier.width(320.dp)) {
                LazyVerticalGrid(
                    columns = AtLeastColumns(TG_TILE_MIN), modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(4) { i -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag("tile_$i")) }
                }
            }
        }
        val a = rule.onNodeWithTag("tile_0").getBoundsInRoot()
        val b = rule.onNodeWithTag("tile_1").getBoundsInRoot()
        assertEquals("both tiles on the first row", a.top, b.top)
        assertTrue("second tile is to the right", b.left > a.right)
    }
}
