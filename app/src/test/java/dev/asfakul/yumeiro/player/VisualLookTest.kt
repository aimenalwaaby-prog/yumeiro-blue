/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.asfakul.yumeiro.player.VisualLook.Look as L

/** R28 item 34: the V2 visual presets: chain plan, cost, labels, saving, one shader per look. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VisualLookTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val cool = HeatGuard.Level.COOL
    private val hot = HeatGuard.Level.HOT

    @After fun reset() = VisualLook.resetForTests()

    @Test fun defaultAddsNothingAndKeepsAnime4k() {
        assertEquals(VisualLook.Plan(restore = true, look = false), VisualLook.plan(L.DEFAULT, true, cool))
        assertEquals(VisualLook.Plan(restore = false, look = false), VisualLook.plan(L.DEFAULT, false, cool))
    }

    @Test fun neverTwoSharpenPassesAndCheapLooksStack() {
        for (x in listOf(L.PIXEL, L.VHS, L.CLARITY)) assertEquals("$x replaces restore", VisualLook.Plan(false, true), VisualLook.plan(x, true, cool))
        for (x in listOf(L.NOIR, L.NEON, L.CRT)) assertEquals("$x stacks on restore", VisualLook.Plan(true, true), VisualLook.plan(x, true, cool))
        for (x in L.entries.filter { it != L.DEFAULT }) assertEquals(VisualLook.Plan(false, true), VisualLook.plan(x, false, cool))
    }

    @Test fun hotDeviceKeepsOnlyCheapLooks() {
        for (x in L.entries.filter { it != L.DEFAULT }) {
            val p = VisualLook.plan(x, false, hot)
            assertEquals("$x on a hot device", x.taps <= VisualLook.CHEAP_TAPS, p.look)
        }
        // A costly look that waits does not take the restore pass away with it.
        assertEquals(VisualLook.Plan(true, false), VisualLook.plan(L.CLARITY, true, hot))
        assertTrue(L.entries.all { it.taps in 0..5 })
    }

    @Test fun labels() {
        assertEquals("", VisualLook.label(L.DEFAULT, 6))
        assertEquals("Noir", VisualLook.label(L.NOIR, 6))
        assertEquals("Pixel · 9 px", VisualLook.label(L.PIXEL, 9))
    }

    @Test fun choicesAreSavedAndClamped() {
        VisualLook.resetForTests(); VisualLook.init(ctx)
        assertEquals(L.DEFAULT, VisualLook.look.value)
        VisualLook.setLook(ctx, L.CRT); VisualLook.setPixel(ctx, 99)
        assertEquals(VisualLook.PIXEL_MAX, VisualLook.pixel.value)
        VisualLook.resetForTests(); VisualLook.init(ctx)
        assertEquals(L.CRT, VisualLook.look.value)
        assertEquals(VisualLook.PIXEL_MAX, VisualLook.pixel.value)
        VisualLook.setPixel(ctx, 0); assertEquals(VisualLook.PIXEL_MIN, VisualLook.pixel.value)
    }

    @Test fun eachLookCompilesItsOwnShaderAndSetsOnlyWhatItReads() {
        val bodies = L.entries.filter { it != L.DEFAULT }.map { VisualLook.body(it) }
        assertEquals("one distinct body per look", bodies.size, bodies.toSet().size)
        for (x in L.entries.filter { it != L.DEFAULT }) {
            val f = VisualLook.fragment(x)
            assertTrue(f.contains("gl_FragColor = vec4(clamp(o, 0.0, 1.0), c4.a)"))
            val reads = Regex("texture2D\\(").findAll(VisualLook.body(x)).count() + 1 // + the centre sample
            assertEquals("$x texture reads per pixel", x.taps, reads)
            for (u in VisualLook.uniformsOf(x)) assertTrue("$x sets $u it reads", u == "uHdr" || VisualLook.body(x).contains(u))
        }
        assertTrue("uPixel only for Pixel", "uPixel" in VisualLook.uniformsOf(L.PIXEL) && "uPixel" !in VisualLook.uniformsOf(L.NOIR))
        assertFalse(runCatching { VisualLook.Effect(L.DEFAULT) }.isSuccess)
    }
}
