/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * r41 item 62: how much liquid glass the app wears, chosen in Settings > Appearance > Glass (per profile,
 * `mt_appearance` "glass_strength").
 *
 * - SOLID: no backdrop blur anywhere; dense glass (lightest on the battery and GPU);
 * - FROSTED (default): blurred page behind chrome and every modal;
 * - CRYSTAL: deeper blur and clearer glass.
 *
 * Whatever the strength, text never drops under 4.5:1: [LiquidGlass.fill] raises a fill's opacity until every ink
 * (primary, secondary, accent) passes over the worst backdrop ([guard]). That is the difference to a fixed multiplier:
 * the glass gets as clear as it can on each theme and tint, and no clearer.
 */
object GlassStyle {
    enum class Strength(val label: String, val detail: String) {
        SOLID("Solid", "No blur. Dense surfaces, lightest on the battery"),
        FROSTED("Frosted", "The page behind softly blurred through the glass"),
        CRYSTAL("Crystal", "Deeper blur and clearer glass"),
    }

    private const val KEY = "glass_strength"
    val strength = mutableStateOf(Strength.FROSTED)

    fun load(c: Context) {
        val v = c.getSharedPreferences("mt_appearance", Context.MODE_PRIVATE).getString(KEY, null)
        strength.value = Strength.entries.firstOrNull { it.name == v } ?: Strength.FROSTED
    }

    fun set(c: Context, s: Strength) {
        strength.value = s
        c.getSharedPreferences("mt_appearance", Context.MODE_PRIVATE).edit().putString(KEY, s.name).apply()
    }

    /** Blur behind navigation chrome (dock, header, music bar). */
    fun chromeBlur(s: Strength): Dp = when (s) { Strength.SOLID -> 0.dp; Strength.FROSTED -> 18.dp; Strength.CRYSTAL -> 26.dp }

    /** Blur of the page behind a modal (window blur). */
    fun sheetBlur(s: Strength): Dp = when (s) { Strength.SOLID -> 0.dp; Strength.FROSTED -> 28.dp; Strength.CRYSTAL -> 40.dp }

    fun blurs(s: Strength): Boolean = s != Strength.SOLID

    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    /** The inks that sit on glass. */
    fun inks(p: MtPalette): List<Color> = listOf(p.textPrimary, p.textSecondary, if (p.isDark) p.accentBright else p.accent)

    /**
     * The lowest opacity at or above [alpha] that keeps every ink at 4.5:1 over [behind] (the worst backdrop the
     * glass can sit on). Pure; steps of 0.01.
     */
    fun guard(p: MtPalette, base: Color, alpha: Float, behind: Color): Float {
        var a = alpha.coerceIn(0f, 1f)
        while (a < 1f) {
            val over = base.copy(alpha = a).compositeOver(behind)
            if (inks(p).all { contrast(it, over) >= 4.5f }) return a
            a = (a + 0.01f).coerceAtMost(1f)
        }
        return 1f
    }

    /** A light tint of the page's ambient colour (the title's poster) into the glass; null = none. */
    fun tinted(base: Color, ambient: Color?, dark: Boolean): Color =
        if (ambient == null || ambient.alpha == 0f) base else lerp(base, ambient.copy(alpha = 1f), if (dark) 0.08f else 0.04f)

    /**
     * The liquid rim: a specular edge, brightest where light would catch the top of the glass, fading down the
     * sides (a flat 1 dp line reads as a border; this reads as a curved, polished edge).
     */
    fun rimBrush(p: MtPalette, topPx: Float, heightPx: Float): Brush {
        val hi = if (p.isDark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.95f)
        val mid = LiquidGlass.rim(p)
        val low = if (p.isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.05f)
        return Brush.verticalGradient(0f to hi, 0.18f to mid, 1f to low, startY = topPx, endY = topPx + heightPx)
    }
}
