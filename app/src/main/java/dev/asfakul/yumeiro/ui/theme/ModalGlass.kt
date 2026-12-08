/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import dev.chrisbanes.haze.HazeState

/**
 * r42: frosted modals, the same backdrop blur as the dock (Haze, RenderEffect), not the window manager's
 * cross-window blur. r41 asked the system to blur behind the sheet's window; many phones report that blur as on
 * but never draw it (battery saver, GPU, vendor builds), so the sheet thinned to see-through glass over a sharp page.
 * AnymeX (MIT, studied, not copied) blurs inside the app too (Flutter BackdropFilter under its dialogs and sheets).
 *
 * The whole app is one blur source ([LocalModalHaze], set in MainActivity); every [dev.asfakul.yumeiro.ui.components.YuSheet]
 * draws a blurred copy of it under its glass. Where no real blur can run the sheet keeps its dense fill, never the
 * thin one: Android 11 and older, low-RAM devices, Settings > Appearance > Glass "Solid", and while a video picture is
 * on screen ([videoOnScreen]; a SurfaceView is a hole in the copy, the sharp picture would show through).
 */
object ModalGlass {
    /** How many video pictures are composed right now (player, Shorts). */
    val videoOnScreen = mutableIntStateOf(0)

    /** Pure: is a sheet frosted (real blur under thin glass) or dense? */
    fun frosted(frostAllowed: Boolean, source: Boolean, blurEnabled: Boolean, strength: GlassStyle.Strength, videoUp: Boolean, testOff: Boolean): Boolean =
        frostAllowed && source && blurEnabled && GlassStyle.blurs(strength) && !videoUp && !testOff
}

/** The app-wide blur source modals frost (null: no source, sheets stay dense). */
val LocalModalHaze = staticCompositionLocalOf<HazeState?> { null }

/** Marks a video picture on screen while composed (sheets then keep the dense glass). */
@Composable
fun VideoOnScreenEffect() {
    DisposableEffect(Unit) {
        ModalGlass.videoOnScreen.intValue += 1
        onDispose { ModalGlass.videoOnScreen.intValue = (ModalGlass.videoOnScreen.intValue - 1).coerceAtLeast(0) }
    }
}
