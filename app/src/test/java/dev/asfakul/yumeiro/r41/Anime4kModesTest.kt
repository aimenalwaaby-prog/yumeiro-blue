package dev.asfakul.yumeiro.r41

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.player.Anime4kV2
import dev.asfakul.yumeiro.player.PictureLook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r41 item 56: Anime4K Off / A / B / C, Full / Half precision, Shadows / Vibrance / Warmth, global + per-title. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Anime4kModesTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() { PictureLook.init(ctx); PictureLook.resetAll(ctx) }
    @After fun tearDown() { PictureLook.resetAll(ctx); PictureLook.resetForTests() }

    @Test fun modesAreDistinctAndOffRunsNothing() {
        val a = Anime4kV2.modeParams(PictureLook.Mode.A)
        val b = Anime4kV2.modeParams(PictureLook.Mode.B)
        val c = Anime4kV2.modeParams(PictureLook.Mode.C)
        assertNotEquals(a, b); assertNotEquals(b, c); assertNotEquals(a, c)
        assertTrue("A restores harder than B", a.sharpen > b.sharpen)
        assertTrue("C denoises", c.denoise > a.denoise && c.denoise > b.denoise)
        val off = Anime4kV2.modeParams(PictureLook.Mode.OFF)
        assertEquals(0f, off.sharpen + off.darken + off.denoise, 0f)
    }

    @Test fun anime4kOnFollowsModeElseLegacySwitch() {
        assertTrue(PictureLook.anime4kOn(PictureLook.Profile(mode = PictureLook.Mode.B), legacy = false))
        assertFalse(PictureLook.anime4kOn(PictureLook.Profile(mode = PictureLook.Mode.OFF), legacy = true))
        assertTrue(PictureLook.anime4kOn(PictureLook.Profile(), legacy = true))
        assertFalse(PictureLook.anime4kOn(PictureLook.Profile(), legacy = false))
    }

    @Test fun precisionHeaders() {
        val full = Anime4kV2.precisionHeader(true)
        assertTrue(full.contains("GL_FRAGMENT_PRECISION_HIGH") && full.contains("precision highp float;") && full.contains("precision mediump float;"))
        assertEquals("precision mediump float;\n", Anime4kV2.precisionHeader(false))
    }

    @Test fun newControlsMoveTheGrade() {
        val n = PictureLook.resolve(PictureLook.Profile())
        val c = PictureLook.Controls()
        assertTrue(PictureLook.resolve(PictureLook.Profile(controls = c.copy(shadows = 1f))).lift > n.lift)
        assertTrue(PictureLook.resolve(PictureLook.Profile(controls = c.copy(shadows = -1f))).black > n.black)
        assertTrue(PictureLook.resolve(PictureLook.Profile(controls = c.copy(vibrance = 1f))).vibrance > n.vibrance)
        assertTrue(PictureLook.resolve(PictureLook.Profile(controls = c.copy(warmth = 1f))).temperature > n.temperature)
        assertTrue(PictureLook.resolve(PictureLook.Profile(controls = c.copy(warmth = -1f))).temperature < n.temperature)
        assertTrue(n.neutral)
    }

    @Test fun globalDefaultAndPerTitleOverrideRoundTrip() {
        val global = PictureLook.Profile(mode = PictureLook.Mode.A, precision = PictureLook.Precision.FULL,
            controls = PictureLook.Controls(shadows = 0.3f, vibrance = 0.4f, warmth = -0.2f))
        PictureLook.save(ctx, global, false, null)
        val title = PictureLook.titleKey("Solo Leveling · S1E3")
        val other = PictureLook.titleKey("Demon Slayer · S1E1")
        assertEquals(global, PictureLook.profileFor(other))
        val only = global.copy(mode = PictureLook.Mode.C, precision = PictureLook.Precision.HALF)
        PictureLook.save(ctx, only, true, title)
        assertEquals(only, PictureLook.profileFor(title))
        assertEquals(global, PictureLook.profileFor(other))
        // Saved and read back from prefs, not only memory.
        PictureLook.resetForTests(); PictureLook.init(ctx)
        assertEquals(PictureLook.Mode.C, PictureLook.profileFor(title).mode)
        assertEquals(PictureLook.Precision.FULL, PictureLook.profileFor(other).precision)
        assertEquals(0.4f, PictureLook.profileFor(other).controls.vibrance, 1e-4f)
    }

    @Test fun oldProfilesHaveNoMode() {
        assertNull(PictureLook.Profile().mode)
        assertEquals(PictureLook.Precision.HALF, PictureLook.Profile().precision)
    }
}
