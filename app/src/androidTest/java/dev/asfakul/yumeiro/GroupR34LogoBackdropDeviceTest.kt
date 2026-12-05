/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.components.AdaptiveLogo
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.Palettes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r34 item 21 on a real device: a white mark on a transparent PNG, drawn by [AdaptiveLogo] on the light palette,
 * gets a dark backdrop (the corner pixels go dark), and on the dark palette it is left alone (corners stay the
 * page colour). Real Coil loading, real decode, real pixels. Log tag YuR34Logo.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34LogoBackdropDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR34Logo", s)

    private fun whiteMark(): String {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawCircle(48f, 48f, 26f, Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true })
        val f = File(ctx.cacheDir, "r34_white_mark.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f.toURI().toString()
    }

    private fun lum(c: Int): Double = (0.2126 * android.graphics.Color.red(c) + 0.7152 * android.graphics.Color.green(c) + 0.0722 * android.graphics.Color.blue(c)) / 255.0

    @Test fun whiteLogoGetsBackdropOnLightThemeOnly() {
        val url = whiteMark()
        rule.setContent {
            Row {
                CompositionLocalProvider(LocalMtPalette provides Palettes.Light) {
                    Box(Modifier.background(Palettes.Light.surface).padding(8.dp)) {
                        AdaptiveLogo(url, null, Modifier.size(64.dp).testTag("logo_light"), surface = Palettes.Light.surface)
                    }
                }
                CompositionLocalProvider(LocalMtPalette provides Palettes.Dark) {
                    Box(Modifier.background(Palettes.Dark.surface).padding(8.dp)) {
                        AdaptiveLogo(url, null, Modifier.size(64.dp).testTag("logo_dark"), surface = Palettes.Dark.surface)
                    }
                }
            }
        }
        // Coil + the sample + the 220 ms fade.
        var light = 1.0; var dark = 0.0
        rule.waitUntil(15_000) {
            val l = rule.onNodeWithTag("logo_light").captureToImage().asAndroidBitmap()
            val d = rule.onNodeWithTag("logo_dark").captureToImage().asAndroidBitmap()
            light = lum(l.getPixel(l.width / 10, l.height / 2)); dark = lum(d.getPixel(d.width / 10, d.height / 2))
            val centre = lum(l.getPixel(l.width / 2, l.height / 2))
            light < 0.3 && centre > 0.8
        }
        log("R34_LOGO light-edge=$light dark-edge=$dark")
        assertTrue("white logo on the light theme has no dark backdrop (edge luminance $light)", light < 0.3)
        assertTrue("dark theme got a backdrop it does not need (edge luminance $dark)", dark < 0.2)
        log("R34_LOGO_RESULT PASS")
    }
}
