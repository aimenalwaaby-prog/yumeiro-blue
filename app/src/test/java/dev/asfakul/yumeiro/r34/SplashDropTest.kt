/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.ui.screens.splash.SplashSky
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r34 K: the opening is v3, "a dream's drop", and the app's sky ripples follow its play button. */
class SplashDropTest {
    private val py = File("../tools/splash/render_splash.py").readText()

    @Test fun clipTellsTheDropStory() {
        for (act in listOf("DROP_AT", "RING_BIRTHS", "ring_path", "ECHO_FROM", "PLAY_FROM", "SHEEN_FROM"))
            assertTrue("the clip has its $act act", act in py)
        val clip = File("src/main/res/raw/yumeiro_splash.mp4")
        assertTrue("clip stays small (${clip.length()} bytes)", clip.length() in 20_000L..160_000L)
    }

    /** r35b: the moon fills 0-100 % as one smooth per-pixel front; no grain rings or strokes are drawn on it. */
    @Test fun moonFillIsOneSmoothFront() {
        assertTrue("the moon fills through smooth_fill", "smooth_fill(cr, fm, fade)" in py)
        assertTrue("no ripple grain on the moon", "grain" !in py.substringAfter("def draw(").substringBefore("# 3. The echo"))
        assertTrue("no gold ripple strokes inside the moon", "a_moon" !in py)
        assertTrue("one keyframe, so no keyframe pulse", "\"-g\", \"600\"" in py)
    }

    @Test fun skyRipplesLeaveAsThePlayButtonForms() {
        val playFrom = Regex("PLAY_FROM, PLAY_TO = ([0-9.]+), ([0-9.]+)").find(py)!!.groupValues[1].toFloat()
        assertTrue("sky ripples (${SplashSky.ECHO_FROM}) start once the play button forms ($playFrom)", SplashSky.ECHO_FROM >= playFrom)
        assertTrue(SplashSky.at(SplashSky.ECHO_FROM + 0.05f, 0f).echo > 0f)
    }
}
