/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.theme.MtPalette
import dev.asfakul.yumeiro.ui.theme.Palettes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * r33 item 27 "One liquid-glass style app-wide; buttons / tabs use the dynamic theme-colour background", read
 * back from the drawn pixels: the outlined button and the unselected tab are the theme accent as glass over the
 * page (not see-through to the page, not a grey card), on a dark and a light theme.
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class GroupR33GlassDeviceTest {
    @get:Rule val rule = createComposeRule()

    private fun near(a: Color, b: Color) = abs(a.red - b.red) < 0.05f && abs(a.green - b.green) < 0.05f && abs(a.blue - b.blue) < 0.05f

    /** A pixel inside the shape, left of the label, away from the rim. */
    private fun fillOf(tag: String): Color {
        val px = rule.onNodeWithTag(tag, true).captureToImage().toPixelMap()
        return px[(px.width * 0.12f).toInt().coerceAtLeast(6), px.height / 2]
    }

    private fun check(name: String, p: MtPalette): Boolean {
        rule.setContent {
            MTPlayerTheme(p) {
                Column(Modifier.background(p.background).padding(16.dp)) {
                    GlassOutlinedButton(onClick = {}, modifier = Modifier.width(200.dp).testTag("g_btn")) { Text("Retry") }
                    PillTabRow(listOf("Selected", "Other"), 0, {}, "g_tab")
                }
            }
        }
        rule.waitForIdle()
        val expected = p.accent.copy(alpha = if (p.isDark) 0.18f else 0.12f).compositeOver(p.background)
        val btn = fillOf("g_btn"); val tab = fillOf("g_tab_1")
        val ok = near(btn, expected) && near(tab, expected) && !near(btn, p.background)
        Log.i("YuR33Glass", "R33GLASS_RESULT_$name ${if (ok) "PASS" else "FAIL"} btn=$btn tab=$tab expected=$expected bg=${p.background}")
        return ok
    }

    @Test fun a_darkThemeAccentGlass() { assertTrue(check("A", Palettes.Dark)) }
    @Test fun b_lightThemeAccentGlass() { assertTrue(check("B", Palettes.Light)) }
}
