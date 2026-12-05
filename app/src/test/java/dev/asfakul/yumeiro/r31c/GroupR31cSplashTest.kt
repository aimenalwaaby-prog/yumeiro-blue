/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import dev.asfakul.yumeiro.ui.screens.splash.SplashSky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r31c group S (item 10): "Minimal splash (AnymeX-like) with the signature background (keeps a custom logo animation,
 * phone + TV full screen); stream loading skeleton must match the details page, not the player".
 *  a the sky is still: Tsuki Night's dusk rising once, no drifting veils and no stars;
 *  b the clip is one calm logo animation: no story lights, glyphs, trails or sparks around the mark;
 *  c the stream loader uses the title page's own skeleton unless the title plays straight away.
 */
class GroupR31cSplashTest {
    private fun src(path: String) = File("src/main/java/dev/asfakul/yumeiro/$path").readText()

    @Test fun a_skyIsStillOnlyTheDuskRises() {
        val fields = SplashSky.Frame::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }
        // r33 K adds light around the mark only (halo, echo, bloom); the sky itself still only has its dusk.
        assertEquals("the dusk plus the mark's own light (no aurora drift, no stars)", listOf("dusk", "halo", "echo", "bloom"), fields)
        for (t in listOf(0.2f, 0.5f, 1f)) assertEquals("the leave does not move the sky's dusk", SplashSky.at(t, 0f).dusk, SplashSky.at(t, 1f).dusk, 0f)
        val s = src("ui/screens/splash/SplashScreen.kt")
        for (gone in listOf("Aurora", "ROSE_A", "STAR_A", "SplashMotion.stars", "starAlpha")) assertFalse("no $gone on the splash", gone in s)
        assertTrue("the dusk gradient (the signature sky) stays", "Brush.verticalGradient(0f to SplashLook.Sky" in s)
    }

    @Test fun b_clipIsOneCalmLogoAnimation() {
        val py = File("../tools/splash/render_splash.py").readText()
        for (gone in listOf("LIGHTS", "PLAYERS", "def glyph", "path_pos", "def spark")) assertFalse("no $gone in the opening clip", gone in py)
        // r34 K (v3): the drop, its ripples, the echo and the sheen replace the trace and glide of v2.
        for (kept in listOf("moon_path", "PLAY_C", "DROP_AT", "ring_path", "ECHO_FROM", "SHEEN_FROM")) assertTrue("the logo animation keeps $kept", kept in py)
        val clip = File("src/main/res/raw/yumeiro_splash.mp4")
        assertTrue("clip is small (${clip.length()} bytes)", clip.length() in 20_000L..160_000L)
    }

    @Test fun c_streamLoaderIsTheDetailsPageSkeleton() {
        val s = src("ui/screens/online/OnlinePlayerUi.kt")
        val start = s.indexOf("opening?.let { item ->")
        assertTrue("the opening layer is there", start >= 0)
        val opening = s.substring(start, s.indexOf("val state = s ?: return", start))
        assertTrue("not direct: the title page skeleton", "if (kind != dev.asfakul.yumeiro.ui.screens.watch.WatchKind.DIRECT)" in opening && "DetailSkeleton(item" in opening)
        assertTrue("the same skeleton as the page", "internal fun DetailSkeleton(preview: OnlineItem?" in src("ui/screens/online/OnlineDetailScreen.kt"))
        assertTrue("no page / series / neutral player loaders left", "opening_the_title_page" !in opening && "loading_episodes" !in opening)
    }
}
