/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.screens.splash.SplashSky
import dev.asfakul.yumeiro.ui.screens.splash.SplashWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r33 stage K: the opening's own choreography around the official mark, on the signature dusk sky.
 * a moonlight halo rises behind the mark, b two echo ripples leave it at the play press, c the name arrives letter by
 * letter and a moonlight sweep crosses it, d the halo blooms as the mark leaves, e the signature sky is kept.
 */
class GroupR33SplashTest {
    private val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/splash/SplashScreen.kt").readText()

    @Test fun a_haloRisesBehindTheMark() {
        assertEquals("no halo before the mark forms", 0f, SplashSky.at(0.1f, 0f).halo, 0f)
        assertTrue("halo up while the mark is whole", SplashSky.at(0.7f, 0f).halo > 0.75f)
        assertTrue("reduced motion keeps a still halo", SplashSky.Still.halo > 0f)
    }

    @Test fun b_echoRipplesLeaveAtThePress() {
        assertEquals(0f, SplashSky.at(SplashSky.ECHO_FROM - 0.01f, 0f).echo, 0f)
        assertTrue(SplashSky.at(SplashSky.ECHO_FROM + 0.1f, 0f).echo in 0.01f..0.99f) // r34 K: the ripples follow the v3 play button
        assertEquals("the ripples are gone before the name settles", 0f, SplashSky.at(1f, 0f).echo, 0f)
        assertTrue("ripples stay around the mark (the calm-sky rule keeps 200 dp clear)", SplashSky.ECHO_MAX_DP < 200f)
    }

    @Test fun c_nameArrivesLetterByLetterThenTheSweep() {
        val n = "Yumeiro".length
        val t = SplashWords.FROM + SplashWords.STEP * 3
        val v = (0 until n).map { SplashWords.letter(t, it, n) }
        for (i in 1 until n) assertTrue("letter $i follows letter ${i - 1}: $v", v[i] <= v[i - 1])
        assertTrue("the first letters are up while the last is still coming: $v", v[0] > 0.3f && v[n - 1] == 0f)
        for (i in 0 until n) assertEquals("every letter is up at the end", 1f, SplashWords.letter(1f, i, n), 1e-4f)
        assertEquals(0f, SplashWords.sheen(0.85f), 0f)
        assertTrue(SplashWords.sheen(0.95f) in 0.01f..0.99f)
        assertTrue("letters draw in graphicsLayer (no recomposition per frame)", "SplashWords.letter(clock.value, i, name.length)" in src)
    }

    @Test fun d_haloBloomsAsTheMarkLeaves() {
        assertEquals(0f, SplashSky.at(1f, 0f).bloom, 0f)
        assertTrue(SplashSky.at(1f, 0.4f).bloom > 0.3f)
        assertEquals("all light gone at the end of the leave", 0f, SplashSky.at(1f, 1f).halo, 1e-4f)
        assertEquals("the dusk itself does not move on the leave", SplashSky.at(1f, 0f).dusk, SplashSky.at(1f, 1f).dusk, 0f)
    }

    @Test fun e_signatureSkyAndMarkKept() {
        assertTrue("Brush.verticalGradient(0f to SplashLook.Sky" in src)
        assertTrue("the official mark clip still plays", "R.raw.yumeiro_splash" in src || "yumeiro_splash" in src)
        assertTrue("the still mark fallback is kept", "YuMark(" in src)
    }
}
