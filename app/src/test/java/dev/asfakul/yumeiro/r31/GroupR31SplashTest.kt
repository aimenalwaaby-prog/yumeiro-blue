/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.screens.splash.SplashLook
import dev.asfakul.yumeiro.ui.screens.splash.SplashMotion
import dev.asfakul.yumeiro.ui.screens.splash.SplashSky
import dev.asfakul.yumeiro.ui.theme.LaunchLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r31 §13 (stage K): the full-screen sky of the opening. */
@RunWith(RobolectricTestRunner::class)
class GroupR31SplashTest {
    @Test fun oneSkyColourFromSystemSplashToApp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val res = ctx.getColor(R.color.splash_sky)
        assertEquals("system splash colour = the sky's base", SplashLook.Sky.toArgb(), res)
        assertEquals("window colour before the first frame = the sky's base", SplashLook.Sky.toArgb(), LaunchLook.SPLASH_SKY)
        assertTrue("not black: the opening has Yumeiro's sky", SplashLook.Sky.toArgb() != 0xFF000000.toInt())
    }

    @Test fun skyRisesFromTheFlatBase() {
        val start = SplashSky.at(0f, 0f)
        assertEquals("first frame: only the flat base (= the system splash)", 0f, start.dusk, 0f)
        assertEquals(0f, start.drift, 0f)
        assertEquals(1f, SplashSky.at(0.75f, 0f).dusk, 1e-4f)
        assertEquals(1f, SplashSky.at(1f, 1f).dusk, 1e-4f)
        var last = -1f
        for (i in 0..20) { val d = SplashSky.at(i / 20f, 0f).drift; assertTrue("aurora drifts one way", d >= last); last = d }
        for (i in 0..10) { val d = SplashSky.at(1f, i / 10f).drift; assertTrue("and keeps going in the leave", d >= last); last = d }
        assertEquals("ends at 1", 1f, last, 1e-4f)
    }

    @Test fun starsFillTheScreenAndLeaveWithTheMark() {
        assertEquals(1f, SplashSky.at(0.5f, 0f).starFade, 0f)
        assertEquals("stars gone at the end of the leave", 0f, SplashSky.at(1f, 1f).starFade, 1e-4f)
        for (s in SplashMotion.stars) {
            val (x, y) = SplashSky.starAt(s, 1f)
            assertTrue("star inside the screen: $x,$y", x in 0f..1f && y in -0.02f..1f)
        }
        assertTrue("stars spread over the whole width", SplashMotion.stars.any { it.x < 0.2f } && SplashMotion.stars.any { it.x > 0.8f })
        assertEquals("reduced motion: the still sky is complete", 1f, SplashSky.Still.dusk, 0f)
    }
}
