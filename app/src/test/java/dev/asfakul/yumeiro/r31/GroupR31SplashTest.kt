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
import dev.asfakul.yumeiro.ui.screens.splash.SplashTiming
import dev.asfakul.yumeiro.ui.theme.Palettes
import dev.asfakul.yumeiro.ui.theme.LaunchLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

    /** v2 (owner, 2 Dec 2026): "a little more darker, like the actual background Yumeiro uses". */
    @Test fun skyIsYumeirosOwnDarkBackground() {
        assertEquals("the base is Tsuki Night's background", Palettes.Dark.background.toArgb(), SplashLook.Sky.toArgb())
        assertTrue("veils are only a hint of colour", SplashLook.AURORA_A <= 0.1f && SplashLook.ROSE_A <= 0.1f && SplashLook.KANA_A <= 0.1f)
        assertTrue("stars dimmer than v1", SplashLook.STAR_A < 1f)
    }

    /** v2: the story starts from the dark, so the Android 12+ system splash shows only the sky colour. */
    @Config(sdk = [36])
    @Test fun systemSplashHasNoIcon() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        for (style in listOf(R.style.Theme_MyApplication, R.style.Theme_Yumeiro_Launch_Light, R.style.Theme_Yumeiro_Launch_Dark, R.style.Theme_Yumeiro_Launch_Black)) {
            val a = ctx.obtainStyledAttributes(style, intArrayOf(android.R.attr.windowSplashScreenAnimatedIcon))
            val id = a.getResourceId(0, 0); a.recycle()
            assertEquals("style $style: no moon on the system splash", R.drawable.ic_launch_blank, id)
        }
        val d = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_launch_blank)!!
        val bmp = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 32, 32); d.draw(android.graphics.Canvas(bmp))
        assertEquals("the blank icon draws nothing", 0, bmp.getPixel(16, 16) ushr 24)
    }

    /** v2: the clip's story (lights, moon, play button) takes 2 s; the words wait until the play button has formed. */
    @Test fun storyFirstThenTheWords() {
        assertTrue(SplashTiming.ANIM_MS >= 2000)
        assertTrue("hold covers the story and the leave", SplashTiming.hold(false, 36) >= SplashTiming.ANIM_MS + SplashTiming.LEAVE_MS)
        for (t in listOf(0f, 0.3f, 0.6f, 0.72f)) assertEquals("no words at $t", 0f, SplashMotion.at(t, true).title, 0f)
        val end = SplashMotion.at(1f, true)
        assertEquals(1f, end.title, 1e-4f); assertEquals(1f, end.tagline, 1e-4f); assertEquals(1f, end.byline, 1e-4f)
    }

    /** v2: a starved decoder (CI 46828437946: 2-5 clip frames) must not leave a dark screen with no logo. */
    @Test fun aLaggingClipGivesWayToTheStillMark() {
        assertTrue("2 frames halfway is lagging", SplashLook.clipLagging(2))
        assertTrue(SplashLook.clipLagging(SplashLook.MIN_CLIP_FRAMES_HALFWAY - 1))
        assertTrue("a real screen (~60 frames halfway) plays the story", !SplashLook.clipLagging(60))
        assertTrue("threshold well under a real screen's 60", SplashLook.MIN_CLIP_FRAMES_HALFWAY in 10..40)
    }
}
