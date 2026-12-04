/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import dev.asfakul.yumeiro.ui.screens.settings.UserGuideScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.theme.MtPalette
import dev.asfakul.yumeiro.ui.theme.Palettes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33 item 32 read from drawn pixels: the User Guide's drawings use the theme's ink, so on a light theme the icon
 * in a mock tile stands out from its tile (it was white on a pale tile) and on a dark theme too.
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class GroupR33ContrastDeviceTest {
    @get:Rule val rule = createComposeRule()

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    private fun iconContrast(name: String, p: MtPalette): Float {
        rule.setContent { MTPlayerTheme(p) { UserGuideScreen(onBack = {}) } }
        rule.waitForIdle()
        runCatching { rule.onNode(androidx.compose.ui.test.hasScrollAction(), true).performScrollToNode(hasTestTag("guide_mock_icon")) }
        rule.waitForIdle()
        val px = rule.onAllNodesWithTag("guide_mock_icon", true)[0].captureToImage().toPixelMap()
        val bg = px[2, 2]
        var best = 1f
        for (x in px.width / 4 until px.width * 3 / 4) for (y in px.height / 4 until px.height * 3 / 4) best = maxOf(best, contrast(px[x, y], bg))
        Log.i("YuR33Contrast", "R33CONTRAST_RESULT_$name ${if (best >= 3f) "PASS" else "FAIL"} icon/tile=$best")
        return best
    }

    @Test fun a_lightThemeGuideInk() { val c = iconContrast("A", Palettes.Light); assertTrue("icon on its tile, light theme: $c", c >= 3f) }
    @Test fun b_darkThemeGuideInk() { val c = iconContrast("B", Palettes.Dark); assertTrue("icon on its tile, dark theme: $c", c >= 3f) }
}
