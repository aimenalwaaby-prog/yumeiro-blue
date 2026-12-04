/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * ROT-1 (owner list 29): turns the video picture in 90° clockwise steps without touching the source,
 * the device orientation or the subtitles.
 *
 * - TextureView renderer (phones by default): the surface view itself is rotated and scaled so the
 *   turned picture still fits (or, in Zoom mode, still fills) the player box. No pipeline change, so
 *   playback never stops.
 * - SurfaceView renderer (TV by default): SurfaceView ignores view rotation, so the turn is a Media3
 *   GPU effect ([gpuDegrees], read by applyEngineLevel) and the player re-fits the rotated frame.
 */
object VideoRotation {
    /** Clockwise degrees the SurfaceView path asks the GPU for (0 = no rotation effect). */
    @Volatile var gpuDegrees: Int = 0

    fun normalize(degrees: Int): Int = ((degrees % 360) + 360) % 360

    fun next(degrees: Int): Int = normalize(normalize(degrees) + 90)

    fun quarterTurn(degrees: Int): Boolean = normalize(degrees) % 180 != 0

    /**
     * R28-46: the resize mode the player's frame is laid out with. "100% Original" (kept as FIXED_WIDTH, the id the
     * dialog and saved choices use) is laid out as Fit and then drawn at native size by [SurfaceTransform]. On a
     * TextureView, Stretch is laid out as Fit too and stretched by view scale: with the GPU picture effects on,
     * Media3 fits every frame inside the output surface (FinalShaderProgramWrapper adds LAYOUT_SCALE_TO_FIT), so a
     * surface laid out at the box size showed a letterboxed picture, the same as Fit.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    fun layoutMode(mode: Int, textureView: Boolean = true): Int = when {
        mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL && textureView -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        // Crop on a TextureView is a view scale too, so the surface keeps one size in every mode. When Crop laid it
        // out bigger, the GPU path kept drawing at the new size into the old buffer after the next change: Stretch
        // and 100% Original showed the picture at 75 % in the bottom-left corner (run 46292085034, Anime4K on).
        mode == androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM && textureView -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        else -> mode
    }

    /** R28-46: the largest [w]×[h]-shaped rectangle inside a [boxW]×[boxH] box (the Fit size), or null. */
    fun fitSize(w: Int, h: Int, boxW: Int, boxH: Int): Pair<Int, Int>? {
        if (w <= 0 || h <= 0 || boxW <= 0 || boxH <= 0) return null
        val k = min(boxW.toFloat() / w, boxH.toFloat() / h)
        return kotlin.math.round(w * k).toInt().coerceAtLeast(1) to kotlin.math.round(h * k).toInt().coerceAtLeast(1)
    }

    fun label(degrees: Int): String = "${normalize(degrees)}°"

    /**
     * Scale for a [width]×[height] view turned by [degrees] inside a [boxW]×[boxH] box. [cover] = the
     * picture fills the box (Zoom mode); otherwise it fits whole. 0° and 180° never change the size.
     */
    fun fitScale(degrees: Int, width: Float, height: Float, boxW: Float, boxH: Float, cover: Boolean): Float {
        if (!quarterTurn(degrees) || width <= 0f || height <= 0f || boxW <= 0f || boxH <= 0f) return 1f
        val sx = boxW / height
        val sy = boxH / width
        return if (cover) max(sx, sy) else min(sx, sy)
    }

    /** Current transform of one player's surface; re-applied on every layout of the surface or its box. */
    class SurfaceTransform {
        var degrees: Int = 0
        var zoom: VideoZoom.State = VideoZoom.State()
        var cover: Boolean = false
        /**
         * R28-46: "100% Original" — the picture at the stream's own pixel size (one video pixel = one screen
         * pixel), centred. The frame is laid out as Fit; a TextureView is then scaled to [videoW]×[videoH], a
         * SurfaceView's frame is laid out at that size. Before, the choice was ExoPlayer's FIXED_WIDTH, which
         * fills the width (a bigger Fit), never the native size.
         */
        var native: Boolean = false
        var videoW: Int = 0
        var videoH: Int = 0
        /** R28-46: Stretch — the picture fills the box, aspect not kept (see [layoutMode]). */
        var stretch: Boolean = false
        /** Where the picture size is read on every layout (the size arrives after the first layout). */
        var player: androidx.media3.common.Player? = null
        private var fixedBuffer = false

        /**
         * The picture size: the player's video size, or — when the GPU effect path has not reported one (it then
         * stays 0×0, the frame never gets an aspect ratio and every mode drew the same fitted picture) — the
         * playing format's own size.
         */
        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
        private fun readSize(): Boolean {
            val p = player ?: return false
            val vs = p.videoSize
            if (vs.width > 0 && vs.height > 0) {
                videoW = (vs.width * (if (vs.pixelWidthHeightRatio > 0f) vs.pixelWidthHeightRatio else 1f)).toInt()
                videoH = vs.height
                return true
            }
            val f = (p as? androidx.media3.exoplayer.ExoPlayer)?.videoFormat ?: return false
            if (f.width <= 0 || f.height <= 0) return false
            val turned = f.rotationDegrees % 180 != 0
            val w = (f.width * (if (f.pixelWidthHeightRatio > 0f) f.pixelWidthHeightRatio else 1f)).toInt()
            videoW = if (turned) f.height else w
            videoH = if (turned) w else f.height
            return false
        }

        /**
         * Re-apply when the picture size becomes known or changes while nothing is laid out again (paused, or the
         * GPU path reporting the size late); removed when the player view leaves the screen.
         */
        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
        fun watch(player: androidx.media3.common.Player, box: androidx.media3.ui.PlayerView) {
            val again = Runnable { box.videoSurfaceView?.let { apply(it, box) } }
            val l = object : androidx.media3.common.Player.Listener {
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { box.post(again) }
                override fun onRenderedFirstFrame() { box.post(again) }
                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { box.post(again) }
            }
            player.addListener(l)
            box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { player.removeListener(l); box.removeOnAttachStateChangeListener(this) }
            })
        }

        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
        fun apply(surface: View, box: View) {
            val reported = readSize()
            val frame = surface.parent as? androidx.media3.ui.AspectRatioFrameLayout
            // The GPU path left the size unreported: give the frame its aspect ratio from the format.
            if (!reported && videoW > 0 && videoH > 0) frame?.setAspectRatio(videoW.toFloat() / videoH)
            if (surface is android.view.SurfaceView) { applyLaidOut(surface, box); return }
            // A scaled TextureView may reach past its frame; the player box (PlayerView) still clips it.
            frame?.clipChildren = false
            (frame?.parent as? android.view.ViewGroup)?.clipChildren = false
            val d = normalize(degrees)
            val turned = quarterTurn(d)
            var sx: Float
            var sy: Float
            if (stretch && surface.width > 0 && surface.height > 0 && box.width > 0 && box.height > 0) {
                sx = (if (turned) box.height else box.width).toFloat() / surface.width
                sy = (if (turned) box.width else box.height).toFloat() / surface.height
            } else {
                val w = surface.width.toFloat(); val h = surface.height.toFloat()
                val s = (if (native && videoW > 0 && surface.width > 0) videoW.toFloat() / surface.width else null)
                    // Crop: the Fit-sized surface scaled until it covers the box (0° and 180°; quarter turns below).
                    ?: (if (cover && !turned && w > 0f && h > 0f && box.width > 0 && box.height > 0) max(box.width / w, box.height / h) else null)
                    ?: fitScale(d, w, h, box.width.toFloat(), box.height.toFloat(), cover)
                sx = s; sy = s
            }
            val visualW = (if (turned) surface.height * sy else surface.width * sx)
            val visualH = (if (turned) surface.width * sx else surface.height * sy)
            val z = if (visualW > 0f && visualH > 0f) VideoZoom.clampPan(zoom, visualW, visualH) else zoom
            surface.rotation = d.toFloat()
            surface.scaleX = z.scale * sx
            surface.scaleY = z.scale * sy
            surface.translationX = z.panX
            surface.translationY = z.panY
        }

        /**
         * GROUP K: a SurfaceView is composited by the system, so view scale is never drawn (pinch zoom
         * did nothing on the TV renderer). There the zoom is done by layout: the video frame (the
         * AspectRatioFrameLayout around the surface) is laid out [VideoZoom.State.scale] times the
         * player box and centred, then panned. The GPU effect already turns the picture there.
         */
        private fun applyLaidOut(surface: View, box: View) {
            val frame = surface.parent as? View ?: return
            val lp = frame.layoutParams ?: return
            val z = if (box.width > 0 && box.height > 0) VideoZoom.clampPan(zoom, box.width.toFloat(), box.height.toFloat()) else zoom
            val nat = native && videoW > 0 && videoH > 0
            val w = when { nat -> (videoW * z.scale).toInt(); z.zoomed -> (box.width * z.scale).toInt(); else -> android.view.ViewGroup.LayoutParams.MATCH_PARENT }
            val h = when { nat -> (videoH * z.scale).toInt(); z.zoomed -> (box.height * z.scale).toInt(); else -> android.view.ViewGroup.LayoutParams.MATCH_PARENT }
            if (lp.width != w || lp.height != h) {
                lp.width = w; lp.height = h
                (lp as? android.widget.FrameLayout.LayoutParams)?.gravity = android.view.Gravity.CENTER
                frame.layoutParams = lp
            }
            frame.translationX = z.panX
            frame.translationY = z.panY
            surface.rotation = 0f; surface.scaleX = 1f; surface.scaleY = 1f
            // R28-46: Stretch on a SurfaceView — the frame is the whole box, but with the GPU effects on Media3 fits
            // the picture inside the surface. A buffer of the picture's own shape (the Fit size) is drawn by the
            // system compositor stretched over the view, which is the Stretch picture with or without the effects.
            val holder = (surface as android.view.SurfaceView).holder
            // Crop: the frame is laid out bigger than the box (ExoPlayer's ZOOM). With the GPU effects on, the effect
            // output kept the old (Fit) buffer size while paused, so Crop showed the picture clipped into the top-left
            // three quarters (TV run 46324977589). A buffer of the picture's shape scaled up by the compositor is the
            // same Crop picture and never changes size between Fit, Crop and Stretch.
            // 100% Original: the frame is the stream's own size. Letting the buffer follow that layout made the effect
            // output a fresh, empty buffer while paused, so TV showed black (run 46331591610). The same picture-shaped
            // buffer, scaled down by the compositor, keeps the last frame on screen.
            val fit = if (stretch || nat || (cover && !z.zoomed)) fitSize(videoW, videoH, box.width, box.height) else null
            if (fit != null) { holder.setFixedSize(fit.first, fit.second); fixedBuffer = true }
            else if (fixedBuffer) { holder.setSizeFromLayout(); fixedBuffer = false }
        }
    }
}
