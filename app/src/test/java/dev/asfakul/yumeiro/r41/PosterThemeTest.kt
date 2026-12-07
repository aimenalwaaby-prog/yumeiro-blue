/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import androidx.compose.ui.graphics.Color
import dev.asfakul.yumeiro.ui.theme.InkOn
import dev.asfakul.yumeiro.ui.theme.Palettes
import dev.asfakul.yumeiro.ui.theme.PosterTheme
import dev.asfakul.yumeiro.ui.theme.playerPaletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** r41 item 64: poster colours are solved for contrast on every theme, for every hue. */
@RunWith(RobolectricTestRunner::class)
class PosterThemeTest {
    private val all = listOf(Palettes.Dark, Palettes.Light, Palettes.Afterglow, Palettes.Morning, Palettes.Noon, Palettes.Afternoon, Palettes.Evening, Palettes.Midnight)
    private val posters = (0 until 360 step 20).flatMap { h -> listOf(0.35f, 0.7f).map { s -> Color.hsv(h.toFloat(), s, 0.78f) } }

    private fun hue(c: Color): Float = FloatArray(3).also { android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), it) }[0]

    @Test fun a_everyPosterOnEveryThemeStaysReadable() {
        for (base in all + all.map { playerPaletteFor(it) }) for (poster in posters) {
            val p = PosterTheme.apply(base, poster)
            for (bg in listOf(p.background, p.surface, p.surfaceContainerHigh, p.bgTop)) {
                assertTrue("${base.scene} $poster accent on $bg ${InkOn.contrast(p.accent, bg)}", InkOn.contrast(p.accent, bg) >= 4.5)
            }
            assertTrue("${base.scene} $poster ink on accent", InkOn.contrast(p.onAccent, p.accent) >= 4.5)
            assertTrue("${base.scene} $poster body text on the washed top", InkOn.contrast(p.textPrimary, p.bgTop) >= 4.5 && InkOn.contrast(p.textSecondary, p.bgTop) >= 4.5)
        }
    }

    @Test fun b_theAccentKeepsThePostersHue() {
        for (base in all) for (poster in posters) {
            val p = PosterTheme.apply(base, poster)
            if (p.accent == base.accent) continue // no readable colour for this hue on this theme: theme kept
            val d = kotlin.math.abs(hue(p.accent) - hue(poster)).let { minOf(it, 360f - it) }
            assertTrue("${base.scene} $poster hue moved $d", d < 8f)
        }
    }

    @Test fun c_mostPostersRecolour() {
        var changed = 0; var total = 0
        for (base in all) for (poster in posters) { total++; if (PosterTheme.apply(base, poster).accent != base.accent) changed++ }
        assertTrue("recoloured $changed of $total", changed >= total * 0.9)
    }

    @Test fun d_noPosterColourKeepsTheTheme() {
        for (base in all) assertSame(base, PosterTheme.apply(base, null))
    }

    @Test fun e_redAndBluePostersGiveDifferentPages() {
        val red = PosterTheme.apply(Palettes.Dark, Color(0xFFD33A2C))
        val blue = PosterTheme.apply(Palettes.Dark, Color(0xFF2C6BD3))
        assertNotEquals(red.accent, blue.accent)
        assertTrue(red.accent.red > red.accent.blue && blue.accent.blue > blue.accent.red)
    }

    @Test fun f_settingIsSavedPerProfile() {
        val ctx = RuntimeEnvironment.getApplication()
        PosterTheme.set(ctx, false); PosterTheme.enabled.value = true
        PosterTheme.load(ctx)
        assertEquals(false, PosterTheme.enabled.value)
        PosterTheme.set(ctx, true)
    }
}
