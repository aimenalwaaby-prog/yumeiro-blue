/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r46

import dev.asfakul.yumeiro.player.FrameBlend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r46 (owner: "Smooth Motion not working"): in-between frames sit on the screen's grid. The old whole factor sent
 * 72 frames a second (24 fps x 3) to a 60 Hz screen, so frames were dropped unevenly and motion stuttered.
 */
class GroupR46MotionGridTest {
    /** Every output timestamp of [frames] real frames at [fps] smoothed for a [hz] screen. */
    private fun outputs(fps: Double, hz: Float, frames: Int = 480, max: Int = 5): List<Long> {
        val pts = (0 until frames).map { Math.round(it * 1_000_000.0 / fps) }
        return (1 until frames).flatMap { i -> FrameBlend.gridSteps(pts[0], pts[i - 1], pts[i], hz, max).map { it.second } }
    }

    private fun assertEven(fps: Double, hz: Float) {
        val ts = outputs(fps, hz)
        val gaps = ts.zipWithNext { a, b -> b - a }
        val step = 1_000_000.0 / hz
        assertTrue("$fps fps on $hz Hz: timestamps rise", gaps.all { it > 0 })
        assertTrue("$fps fps on $hz Hz: every gap one grid step (${gaps.minOrNull()}..${gaps.maxOrNull()})", gaps.all { kotlin.math.abs(it - step) <= 1.0 })
        val rate = ts.size / ((ts.last() - ts.first()) / 1e6 + step / 1e6)
        assertEquals("$fps fps on $hz Hz: output rate", hz.toDouble(), rate, 0.6)
    }

    @Test fun a_24on60IsEven60NotUneven72() {
        assertEven(24.0, 60f)
        val two = FrameBlend.gridSteps(0, 0, 41_667, 60f, 5)
        assertEquals(listOf(16_667L, 33_333L), two.map { it.second })
        assertEquals(0.4f, two[0].first, 0.01f)
    }

    @Test fun b_filmAndTvRatesOn60And120() {
        for (fps in listOf(23.976, 24.0, 25.0, 29.97, 30.0)) { assertEven(fps, 60f); assertEven(fps, 120f) }
        assertEven(24.0, 90f)
    }

    @Test fun c_integerRatiosKeepEveryRealFrame() {
        val s = FrameBlend.gridSteps(0, 0, 33_333, 60f, 5)
        assertEquals(listOf(0.5f, 1f), s.map { Math.round(it.first * 100) / 100f })
        assertEquals(5, FrameBlend.gridSteps(0, 0, 41_667, 120f, 5).size)
    }

    @Test fun d_nothingToGainOrNotAllowed() {
        assertEquals(listOf(1f to 16_667L), FrameBlend.gridSteps(0, 0, 16_667, 60f, 5)) // already 60 fps
        assertEquals(listOf(1f to 500_000L), FrameBlend.gridSteps(0, 0, 500_000, 60f, 5)) // a seek or gap
        assertEquals(listOf(1f to 41_667L), FrameBlend.gridSteps(0, 0, 41_667, 60f, 1)) // heat cap
        // 24 fps on 144 Hz wants 6 a frame; the cap of 5 gives the even split (120 fps).
        assertEquals(5, FrameBlend.gridSteps(0, 0, 41_667, 144f, 5).size)
    }
}
