/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r42

import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.YuSheetDefaults
import dev.asfakul.yumeiro.ui.screens.video.ActionRowSize
import dev.asfakul.yumeiro.ui.screens.video.PlayerTimeSize
import dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength
import dev.asfakul.yumeiro.ui.theme.ModalGlass
import dev.asfakul.yumeiro.ui.theme.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** r42: frosted modals blurred in the app (like the dock) and the player row at AnymeX's measures. */
@RunWith(RobolectricTestRunner::class)
class R42GlassAndPlayerSizesTest {
    private val main = File("src/main/java/dev/asfakul/yumeiro").takeIf { it.exists() } ?: File("app/src/main/java/dev/asfakul/yumeiro")
    private fun src(path: String) = File(main, path).readText()

    @Test fun a_frostedOnlyWithARealBlur() {
        assertTrue(ModalGlass.frosted(true, true, true, Strength.FROSTED, videoUp = false, testOff = false))
        assertFalse("no source", ModalGlass.frosted(true, false, true, Strength.FROSTED, false, false))
        assertFalse("blur off (Android 11, low RAM)", ModalGlass.frosted(true, true, false, Strength.FROSTED, false, false))
        assertFalse("Solid", ModalGlass.frosted(true, true, true, Strength.SOLID, false, false))
        assertFalse("a video picture on screen", ModalGlass.frosted(true, true, true, Strength.FROSTED, true, false))
        assertFalse("sheet opted out", ModalGlass.frosted(false, true, true, Strength.FROSTED, false, false))
    }

    /** Dark frosted sheets let about a fifth of the (blurred) page through, like the dock (0.78 glass, no dim). */
    @Test fun b_frostedSheetIsClearGlass() {
        for (p in listOf(Palettes.Dark, Palettes.Afterglow, Palettes.Midnight, Palettes.Evening)) {
            val a = YuSheetDefaults.container(p, true, null, Strength.FROSTED).alpha
            val through = (1f - YuSheetDefaults.glassDim(true, true)) * (1f - a)
            assertTrue("${p.scene}: ${"%.3f".format(through)} of the page shows through (glass $a)", through >= 0.15f)
            val dense = YuSheetDefaults.container(p, false, null, Strength.FROSTED).alpha
            assertTrue("${p.scene}: without blur the sheet is dense ($dense)", dense >= 0.9f)
        }
    }

    @Test fun c_blurIsTheAppsOwnEverywhere() {
        val act = src("MainActivity.kt")
        assertTrue(act.contains(".hazeSource(modalHaze)"))
        assertTrue(act.contains("LocalModalHaze provides modalHaze"))
        val sheet = src("ui/components/YuSheet.kt")
        assertTrue(sheet.contains(".hazeEffect(haze)"))
        assertFalse(sheet.contains("blurBehindRadius"))
        assertTrue(sheet.contains("containerColor = if (frosted) Color.Transparent else fill"))
        assertTrue(src("ui/screens/video/VideoPlayerModal.kt").contains("VideoOnScreenEffect()"))
        assertTrue(src("ui/screens/youtube/ShortsPlayer.kt").contains("VideoOnScreenEffect()"))
    }

    /** AnymeX ControlButton (compact): 36 dp tile, 20 dp icon, 3 dp margins (42 dp pitch); time 14 sp semibold. */
    @Test fun d_playerRowAtAnymexMeasures() {
        assertEquals(36.dp, ActionRowSize.Tile)
        assertEquals(20.dp, ActionRowSize.Icon)
        assertEquals(42.dp, ActionRowSize.Width)
        assertTrue(ActionRowSize.Height >= 44.dp)
        assertEquals(14f, PlayerTimeSize.SP)
        assertTrue(src("ui/screens/video/VideoPlayerControls.kt").contains("fontFeatureSettings = \"tnum\""))
    }
}
