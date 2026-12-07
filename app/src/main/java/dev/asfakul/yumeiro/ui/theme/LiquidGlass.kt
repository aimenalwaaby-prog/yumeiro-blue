/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * r31 corrections item 2: one liquid-glass material for the whole app (replaces R19 THEME-1 "solid
 * surfaces"). Every glass surface is the same recipe, from the one palette, on every theme:
 *
 * - fill: cards use the palette's see-through [MtPalette.glass]; chrome and sheets use [fill], the theme
 *   surface made see-through so the feed under the dock and the floating header shows through;
 * - rim: a 1 dp light edge (white on dark themes, a soft dark line on light ones);
 * - blur: a backdrop blur ([BlurRadius]) behind navigation chrome only (dock, music bar, floating header,
 *   TV rail), never behind reading surfaces. Blur runs on Android 12+ and not on low-RAM devices; without it
 *   the fill turns denser ([fill] with blur = false) so text keeps 4.5:1 over posters.
 *
 * Text never sits on glass with less than 4.5:1 (see [alpha]); card glass is the palette's own [MtPalette.glass]
 * over the one solid page backdrop.
 */
object LiquidGlass {
    enum class Level { CHROME, SHEET }

    val BlurRadius: Dp = 18.dp

    /**
     * r34 item 11: the backdrop is blurred from a third-size copy. With an 18 dp radius the picture is the same, but
     * the GPU blurs a ninth of the pixels on every frame the page under the glass moves (page moves profiled at
     * 46-72 % of main-thread time waiting on the render thread, GroupR34NavLagDeviceTest).
     */
    const val INPUT_SCALE = 1f / 3f
    val InputScale: dev.chrisbanes.haze.HazeInputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(INPUT_SCALE)

    /** Test hook (device A/B only): true turns the chrome's backdrop blur off for the whole app. */
    val testBlurOff = androidx.compose.runtime.mutableStateOf(false)
    val Rim: Dp = 1.dp

    /** Base tone each glass level starts from (the theme surface family). */
    private fun base(p: MtPalette, level: Level): Color = when (level) {
        Level.CHROME -> if (p.isDark) androidx.compose.ui.graphics.lerp(p.surfaceContainerHigh, Color.Black, 0.45f) else p.surface
        Level.SHEET -> p.surfaceContainerHigh
    }

    /**
     * Fill alpha, picked so text keeps 4.5:1 in the worst case (checked in GroupR31cGlassTest):
     * - chrome without blur over any poster (pure white under a dark bar, pure black under a light one);
     * - sheets over the scrimmed page or a black video. Light themes' secondary / hint inks only just reach 4.5:1
     *   on their opaque sheet, so light sheets stay opaque (glass there is the rim and the top sheen).
     * With a backdrop blur behind, chrome is thinner (the blur averages the posters out).
     */
    fun alpha(level: Level, blur: Boolean, dark: Boolean): Float = when (level) {
        Level.CHROME -> if (blur) (if (dark) 0.78f else 0.82f) else (if (dark) 0.90f else 0.92f)
        // r41 item 62: with the window manager blurring the page behind (frosted), dark sheets are real glass.
        Level.SHEET -> if (dark) (if (blur) 0.78f else 0.95f) else 1f
    }

    fun fill(p: MtPalette, level: Level, blur: Boolean = false): Color = base(p, level).copy(alpha = alpha(level, blur, p.isDark))

    fun rim(p: MtPalette): Color = if (p.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    /** Backdrop blur is used on Android 12+ (RenderEffect) and never on a low-RAM device. Pure. */
    fun blurAllowed(sdk: Int, lowRam: Boolean): Boolean = sdk >= 31 && !lowRam

    fun blurAllowed(context: android.content.Context): Boolean = blurAllowed(
        android.os.Build.VERSION.SDK_INT,
        (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true,
    )
}

/** The backdrop the app's chrome blurs (the tab pages / sub-page under the dock and header); null = no blur. */
val LocalGlassHaze = staticCompositionLocalOf<HazeState?> { null }

/**
 * Liquid glass behind navigation chrome: backdrop blur of [LocalGlassHaze] when there is one (and blur is
 * allowed), else a denser fill. Callers clip to their shape before this.
 */
@Composable
fun Modifier.liquidChrome(): Modifier {
    val p = LocalMtPalette.current
    val haze = LocalGlassHaze.current
    val blur = haze != null && haze.blurEnabled
    val fill = LiquidGlass.fill(p, LiquidGlass.Level.CHROME, blur)
    return if (haze != null && blur) hazeEffect(haze) {
        blurRadius = LiquidGlass.BlurRadius
        inputScale = LiquidGlass.InputScale
        noiseFactor = 0f
        backgroundColor = p.background
        tints = listOf(HazeTint(fill))
        fallbackTint = HazeTint(LiquidGlass.fill(p, LiquidGlass.Level.CHROME, blur = false))
    } else background(fill)
}

/**
 * r33 item 27: the one glass for buttons and tabs — the dynamic theme colour (the palette's accent, so it follows
 * the theme, the accent picker and Material You) laid as see-through glass with an accent rim. Text on it is the
 * theme's primary ink (>= 4.5:1 on every theme x accent, checked in GroupR33GlassTest).
 */
object AccentGlass {
    fun alpha(dark: Boolean): Float = if (dark) 0.18f else 0.12f
    fun fill(p: MtPalette): Color = p.accent.copy(alpha = alpha(p.isDark))
    fun rim(p: MtPalette): Color = p.accent.copy(alpha = if (p.isDark) 0.55f else 0.45f)
    /** The fill as drawn over the page backdrop (for contrast checks). */
    fun over(p: MtPalette, under: Color = p.background): Color = fill(p).compositeOver(under)
}
