package dev.asfakul.yumeiro.r41

import dev.asfakul.yumeiro.player.FrameBlend
import dev.asfakul.yumeiro.player.HeatGuard
import dev.asfakul.yumeiro.player.PictureLook.Interp
import dev.asfakul.yumeiro.ui.motion.FluidMotion
import dev.asfakul.yumeiro.ui.motion.FluidMotion.Cap
import dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh
import dev.asfakul.yumeiro.ui.motion.FluidMotion.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r41 item 61: Fluid Motion decisions (pure). */
class FluidMotionTest {
    private val s120 = Screen(120f, listOf(60f, 90f, 120f), adaptive = false)
    private val ltpo = Screen(120f, listOf(1f, 10f, 60f, 120f), adaptive = true)
    private val s144 = Screen(144f, listOf(60f, 120f, 144f))
    private val s60 = Screen(60f, listOf(60f))
    private val cool = HeatGuard.Level.COOL

    @Test fun screenOfKeepsOnlyTheCurrentResolution() {
        val modes = listOf(Triple(1080, 2400, 60f), Triple(1080, 2400, 120f), Triple(720, 1600, 90f), Triple(1080, 2400, 90.000001f))
        val s = FluidMotion.screenOf(120f, modes, 1080, 2400, adaptive = false)
        assertEquals(listOf(60f, 90f, 120f), s.rates)
        assertEquals(120f, s.maxHz)
    }

    @Test fun autoLeavesItToTheSystemHighestPinsMax60Pins60() {
        assertNull(FluidMotion.decide(Refresh.AUTO, ltpo, cool, false, false, null).hz)
        assertEquals(144f, FluidMotion.decide(Refresh.MAX, s144, cool, false, false, null).hz)
        assertEquals(60f, FluidMotion.decide(Refresh.CAP_60, s120, cool, false, false, null).hz)
        // A 60 Hz screen: nothing to pin.
        assertNull(FluidMotion.decide(Refresh.CAP_60, s60, cool, false, false, null).hz)
    }

    @Test fun batteryHeatLowEndAndReducedMotionCapAt60() {
        assertEquals(Cap.BATTERY_OR_HEAT, FluidMotion.decide(Refresh.MAX, s120, HeatGuard.Level.WARM, false, false, null).cap)
        assertEquals(60f, FluidMotion.decide(Refresh.MAX, s120, HeatGuard.Level.HOT, false, false, null).hz)
        assertEquals(Cap.LOW_END, FluidMotion.decide(Refresh.MAX, s120, cool, true, false, null).cap)
        assertEquals(Cap.REDUCED_MOTION, FluidMotion.decide(Refresh.AUTO, s120, cool, false, true, null).cap)
        assertEquals(60f, FluidMotion.decide(Refresh.AUTO, s120, cool, false, true, 120f).hz)
    }

    @Test fun interpolatedVideoAsksForItsRate() {
        assertEquals(120f, FluidMotion.decide(Refresh.AUTO, s120, cool, false, false, 120f).hz)
        assertEquals(60f, FluidMotion.decide(Refresh.AUTO, s120, cool, false, false, 60f).hz)
        assertEquals(144f, FluidMotion.decide(Refresh.AUTO, s144, cool, false, false, 130f).hz)
    }

    @Test fun videoTarget() {
        assertNull(FluidMotion.videoTarget(Interp.OFF, s120, cool, false))
        assertEquals(120f, FluidMotion.videoTarget(Interp.AUTO, s120, cool, false))
        assertEquals("r46: Auto smooths to 60 on a 60 Hz screen", 60f, FluidMotion.videoTarget(Interp.AUTO, s60, cool, false))
        assertEquals(60f, FluidMotion.videoTarget(Interp.FPS60, s120, cool, false))
        assertEquals(60f, FluidMotion.videoTarget(Interp.FPS120, s60, cool, false))
        assertEquals(120f, FluidMotion.videoTarget(Interp.FPS120, s144, cool, false))
        assertNull(FluidMotion.videoTarget(Interp.FPS120, s120, HeatGuard.Level.WARM, false))
        assertNull(FluidMotion.videoTarget(Interp.FPS120, s120, cool, true))
    }

    @Test fun blendFactorsAndTimestamps() {
        assertEquals(2, FrameBlend.factor(60f, 33_333, 5))   // 30 → 60
        assertEquals(5, FrameBlend.factor(120f, 41_708, 5))  // 23.976 → 120
        assertEquals(4, FrameBlend.factor(120f, 33_333, 5))  // 30 → 120
        assertEquals(2, FrameBlend.factor(120f, 41_708, 2))  // capped
        assertEquals(1, FrameBlend.factor(60f, 16_667, 5))   // already 60
        assertEquals(1, FrameBlend.factor(120f, 500_000, 5)) // a seek / gap
        assertEquals(listOf(20_000L), FrameBlend.inBetween(0, 40_000, 2))
        assertEquals(listOf(10_000L, 20_000L, 30_000L), FrameBlend.inBetween(0, 40_000, 4))
        assertTrue(FrameBlend.inBetween(0, 40_000, 1).isEmpty())
    }

    /** r42: the motion search's grey copy and how far an in-between frame travels for each intensity. */
    @Test fun motionSearchSizesAndTravel() {
        assertEquals(384 to 216, FrameBlend.smallSize(1920, 1080))
        assertEquals(320 to 184, FrameBlend.smallSize(320, 184))
        assertEquals(0.5f, FrameBlend.travel(0.5f, 1f), 1e-6f)
        assertEquals(0.25f, FrameBlend.travel(0.25f, 1f), 1e-6f)
        assertEquals(0f, FrameBlend.travel(0.25f, 0f), 1e-6f)
        assertEquals(1f, FrameBlend.travel(0.75f, 0f), 1e-6f)
        assertEquals(0.0875f, FrameBlend.travel(0.25f, 0.35f), 1e-5f)
        // The search guard: a GPU far over budget drops it at once, a steady average over budget after four timings.
        assertEquals(1000f / 60f * 0.5f, FrameBlend.searchBudgetMs(60f), 1e-4f)
        assertTrue(FrameBlend.keepSearch(3f, 3f, 8.3f, 1))
        assertFalse(FrameBlend.keepSearch(400f, 400f, 8.3f, 1))
        assertTrue(FrameBlend.keepSearch(10f, 10f, 8.3f, 3))
        assertFalse(FrameBlend.keepSearch(10f, 10f, 8.3f, 4))
    }
}
