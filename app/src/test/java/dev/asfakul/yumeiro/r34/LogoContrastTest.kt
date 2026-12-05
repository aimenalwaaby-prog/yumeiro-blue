/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.ui.components.LogoContrast
import dev.asfakul.yumeiro.ui.components.LogoContrast.Backdrop
import org.junit.Assert.assertEquals
import org.junit.Test

/** r34 item 21: a white (or black) logo on a transparent background gets a contrasting backdrop, nothing else does. */
class LogoContrastTest {
    /** [share] of the pixels drawn in [argb]; the rest transparent. */
    private fun logo(argb: Int, share: Float): IntArray = IntArray(100) { if (it < (share * 100).toInt()) argb else 0x00000000 }
    private val white = 0xFFFFFFFF.toInt(); private val black = 0xFF000000.toInt(); private val red = 0xFFE53935.toInt()
    private val light = 0.96f; private val dark = 0.03f

    @Test fun whiteMarkOnLightThemeGetsDarkBackdrop() {
        assertEquals(Backdrop.DARK, LogoContrast.decide(LogoContrast.measure(logo(white, 0.4f)), light))
        assertEquals(Backdrop.NONE, LogoContrast.decide(LogoContrast.measure(logo(white, 0.4f)), dark))
    }

    @Test fun blackMarkOnDarkThemeGetsLightBackdrop() {
        assertEquals(Backdrop.LIGHT, LogoContrast.decide(LogoContrast.measure(logo(black, 0.5f)), dark))
        assertEquals(Backdrop.NONE, LogoContrast.decide(LogoContrast.measure(logo(black, 0.5f)), light))
    }

    @Test fun opaqueTilesAndColourfulMarksStayAsTheyAre() {
        assertEquals(Backdrop.NONE, LogoContrast.decide(LogoContrast.measure(logo(white, 1f)), light))
        assertEquals(Backdrop.NONE, LogoContrast.decide(LogoContrast.measure(logo(red, 0.5f)), light))
        val s = LogoContrast.measure(logo(white, 0.25f))
        assertEquals(0.75f, s.clear, 0.001f); assertEquals(1f, s.light, 0.001f)
    }
}

/** r34 item 21: the loader's gold mark gets the dark medallion on light themes only. */
class YuLoaderMedallionTest {
    @Test fun medallionOnlyOnLightThemes() {
        assertEquals(true, dev.asfakul.yumeiro.ui.components.YuLoaderSpec.medallion(darkTheme = false))
        assertEquals(false, dev.asfakul.yumeiro.ui.components.YuLoaderSpec.medallion(darkTheme = true))
    }
}
