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
 * A sheet is its own window (a dialog), so a blur source in the app's window cannot be read from it (device run
 * 47995203213: the sheet drew a flat tint, no page at all). Each [dev.asfakul.yumeiro.ui.components.YuSheet] therefore
 * takes a small copy of the app's window as it opens ([snapshot], PixelCopy at a quarter size: no per-frame cost) and
 * draws it blurred (RenderEffect) under its glass, lined up with the page behind it as the sheet slides.
 * [LocalModalHaze] (MainActivity) only says whether real blur may run here. Where no real blur can run the sheet keeps its dense fill, never the
 * thin one: Android 11 and older, low-RAM devices, Settings > Appearance > Glass "Solid", and while a video picture is
 * on screen ([videoOnScreen]; a SurfaceView is a hole in the copy, the sharp picture would show through).
 */
object ModalGlass {
    /** How many video pictures are composed right now (player, Shorts). */
    val videoOnScreen = mutableIntStateOf(0)

    /** How much smaller than the window the copy is (the blur hides it; a quarter is a sixteenth of the memory). */
    const val SNAPSHOT_SCALE = 4

    /** A small copy of [window] (the page under a sheet), or null when it cannot be read. */
    suspend fun snapshot(window: android.view.Window): androidx.compose.ui.graphics.ImageBitmap? {
        val v = window.decorView
        if (v.width <= 0 || v.height <= 0 || android.os.Build.VERSION.SDK_INT < 26) return null
        val bmp = android.graphics.Bitmap.createBitmap((v.width / SNAPSHOT_SCALE).coerceAtLeast(1), (v.height / SNAPSHOT_SCALE).coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        return kotlinx.coroutines.suspendCancellableCoroutine { c ->
            try {
                android.view.PixelCopy.request(window, bmp, { r ->
                    if (c.isActive) c.resumeWith(Result.success(if (r == android.view.PixelCopy.SUCCESS) bmp.asImageBitmapCompat() else null))
                }, android.os.Handler(android.os.Looper.getMainLooper()))
            } catch (e: IllegalArgumentException) {
                if (c.isActive) c.resumeWith(Result.success(null))
            }
        }
    }

    private fun android.graphics.Bitmap.asImageBitmapCompat() = androidx.compose.ui.graphics.asImageBitmap(this)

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
