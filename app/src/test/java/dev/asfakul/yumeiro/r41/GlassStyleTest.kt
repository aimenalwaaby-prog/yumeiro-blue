/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.asfakul.yumeiro.ui.components.YuSheetDefaults
import dev.asfakul.yumeiro.ui.theme.GlassStyle
import dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength
import dev.asfakul.yumeiro.ui.theme.LiquidGlass
import dev.asfakul.yumeiro.ui.theme.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** r41 item 62: glass strength (Solid / Frosted / Crystal), contrast guard, poster tint and the liquid rim. */
@RunWith(RobolectricTestRunner::class)
class GlassStyleTest {
    private val all = listOf(Palettes.Dark, Palettes.Light, Palettes.Afterglow, Palettes.Morning, Palettes.Noon, Palettes.Afternoon, Palettes.Evening, Palettes.Midnight)
    private val tints = listOf(null, Color(0xFFE0453A), Color(0xFF2EC4D6), Color(0xFFF2D04B), Color(0xFF7A4BD8))
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    @Test fun a_everyStrengthAndTintKeepsSheetText4_5ToOne() {
        for (p in all) for (s in Strength.entries) for (t in tints) for (frosted in listOf(false, true)) {
            val dim = YuSheetDefaults.glassDim(p.isDark, frosted)
            // r42: light frosted sheets sit on their white wash over the page; the worst page is black.
            val behind = if (p.isDark) Color.Black.copy(alpha = dim).compositeOver(Color.White)
                else if (frosted && GlassStyle.blurs(s)) YuSheetDefaults.glassWash(false).compositeOver(Color.Black) else Color.Black
            val sheet = YuSheetDefaults.container(p, frosted, t, s).compositeOver(behind)
            for (ink in GlassStyle.inks(p)) assertTrue("${p.scene} $s $t frosted=$frosted ${contrast(ink, sheet)}", contrast(ink, sheet) >= 4.5f)
        }
    }

    @Test fun b_chromeWithoutBlurKeeps4_5ToOneWithAnyTint() {
        for (p in all) for (t in tints) {
            val worst = if (p.isDark) Color.White else Color.Black
            val bar = LiquidGlass.fill(p, LiquidGlass.Level.CHROME, blur = false, ambient = t).compositeOver(worst)
            for (ink in GlassStyle.inks(p)) assertTrue("${p.scene} $t ${contrast(ink, bar)}", contrast(ink, bar) >= 4.5f)
        }
    }

    @Test fun c_crystalIsClearerThanFrostedAndSolidDoesNotBlur() {
        for (p in all.filter { it.isDark }) {
            assertTrue(YuSheetDefaults.container(p, true, null, Strength.CRYSTAL).alpha <= YuSheetDefaults.container(p, true, null, Strength.FROSTED).alpha)
            assertTrue(YuSheetDefaults.container(p, true, null, Strength.FROSTED).alpha < YuSheetDefaults.container(p, false, null, Strength.FROSTED).alpha)
        }
        assertFalse(GlassStyle.blurs(Strength.SOLID))
        assertTrue(GlassStyle.sheetBlur(Strength.CRYSTAL) > GlassStyle.sheetBlur(Strength.FROSTED))
        assertTrue(GlassStyle.chromeBlur(Strength.CRYSTAL) > GlassStyle.chromeBlur(Strength.FROSTED))
    }

    @Test fun d_guardOnlyRaisesWhatIsNeeded() {
        val p = Palettes.Dark
        val base = p.surfaceContainerHigh
        // Over black any alpha is fine for light ink: the guard keeps the asked value.
        assertEquals(0.5f, GlassStyle.guard(p, base, 0.5f, Color.Black), 0.001f)
        // Over white a near-transparent dark glass cannot carry white text: raised.
        assertTrue(GlassStyle.guard(p, base, 0.05f, Color.White) > 0.5f)
    }

    @Test fun e_tintMovesTheGlassTowardThePoster() {
        val p = Palettes.Dark
        val red = Color(0xFFE0453A)
        val plain = YuSheetDefaults.container(p, true, null, Strength.FROSTED)
        val tinted = YuSheetDefaults.container(p, true, red, Strength.FROSTED)
        assertTrue("red channel up", tinted.red > plain.red)
    }

    @Test fun f_strengthIsSavedAndLoaded() {
        val ctx = RuntimeEnvironment.getApplication()
        GlassStyle.set(ctx, Strength.CRYSTAL)
        GlassStyle.strength.value = Strength.FROSTED
        GlassStyle.load(ctx)
        assertEquals(Strength.CRYSTAL, GlassStyle.strength.value)
        GlassStyle.set(ctx, Strength.FROSTED)
    }
}
