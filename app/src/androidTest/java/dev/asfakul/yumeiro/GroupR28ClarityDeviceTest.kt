/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PictureChain
import dev.asfakul.yumeiro.player.PictureLook
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * R28 item 27, on real playback: the app's player factory, the real effect path ([applyEngineLevel]) and the pixels that
 * actually reach the screen (PixelCopy of the SurfaceView). The clip is paused on one frame; for every picture control
 * and every video filter the frame is captured again and compared with the neutral capture. A control that does not
 * move the picture by a visible amount fails. Log tag YuClarity; GR28_CLARITY_RESULT PASS is the evidence.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28ClarityDeviceTest {
    companion object {
        const val HUE_BINS = 12
        // Run 46179015971: the notification permission dialog sat over the picture. Granted before the activity starts.
        @JvmStatic @org.junit.BeforeClass fun grantFirst() = FirstRun.grant()
    }
    @get:Rule val hang = HangDumpRule()
    @get:Rule val scenario = ActivityScenarioRule(MainActivity::class.java)
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var player: ExoPlayer? = null
    private var surface: SurfaceView? = null
    private var a4kWas = false
    private val copyThread = HandlerThread("clarity-copy").apply { start() }

    private fun log(s: String) = Log.w("YuClarity", s)
    private fun <T> main(block: () -> T): T { val r = AtomicReference<T>(); inst.runOnMainSync { r.set(block()) }; return r.get() }

    @Before fun setUp() {
        a4kWas = VideoPrefs.anime4k.value
        VideoPrefs.setAnime4k(ctx, false)
        PictureLook.init(ctx); PictureLook.resetAll(ctx)
    }

    @After fun tearDown() {
        main { player?.release() }
        copyThread.quitSafely()
        PictureLook.resetAll(ctx); PictureLook.resetForTests(); VideoPrefs.setAnime4k(ctx, a4kWas)
    }

    /**
     * The whole composed screen from SurfaceFlinger (what the user sees). PixelCopy of the SurfaceView gave the
     * same bitmap for every grade on all four emulators (runs 46177153240 / 46176666046: mean 0, max 0), so
     * the frame is read the way the screen shows it. The mean luma is logged so a blank capture is visible.
     */
    private fun capture(): Bitmap {
        val shot = inst.uiAutomation.takeScreenshot() ?: error("screenshot failed")
        val bmp = shot.copy(Bitmap.Config.ARGB_8888, false)
        var luma = 0L; var n = 0
        var y = 0; while (y < bmp.height) { var x = 0; while (x < bmp.width) { val c = bmp.getPixel(x, y); luma += ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10; n++; x += bmp.width / 32 }; y += bmp.height / 32 }
        log("capture ${bmp.width}x${bmp.height} meanLuma=${luma / n.coerceAtLeast(1)}")
        return bmp
    }

    /** Picture statistics of the video area (the 16:9 band in the middle of the full-screen SurfaceView). */
    /** [hues]: share of the coloured samples in each of 12 hue sectors (a hue turn moves colours between sectors while
     *  the frame's mean RGB can stay put: device run 46220674418 measured 1.9 on api36 with the mean). */
    data class Stats(val l: Double, val sd: Double, val chroma: Double, val r: Double, val g: Double, val b: Double, val edge: Double, val hues: DoubleArray = DoubleArray(HUE_BINS)) {
        override fun toString() = "L=%.1f sd=%.1f chroma=%.1f rgb=%.0f/%.0f/%.0f edge=%.2f hues=%s".format(l, sd, chroma, r, g, b, edge, hues.joinToString(",") { "%.2f".format(it) })
        /** Total-variation distance of the hue sectors, in percent of the coloured samples. */
        fun hueShift(o: Stats) = hues.indices.sumOf { kotlin.math.abs(hues[it] - o.hues[it]) } / 2 * 100
    }

    private fun stats(bmp: Bitmap): Stats {
        val h = (bmp.width * 9 / 16).coerceAtMost(bmp.height)
        val top = (bmp.height - h) / 2 + h / 10; val bottom = top + h * 8 / 10
        val left = bmp.width / 10; val right = bmp.width * 9 / 10
        var n = 0; var sl = 0.0; var sl2 = 0.0; var sc = 0.0; var sr = 0.0; var sg = 0.0; var sb = 0.0; var se = 0.0; var ne = 0
        val hues = DoubleArray(HUE_BINS); var nh = 0
        var y = top
        while (y < bottom) {
            var x = left
            var prev = -1.0
            while (x < right) {
                val c = bmp.getPixel(x, y)
                val r = (c shr 16 and 255).toDouble(); val g = (c shr 8 and 255).toDouble(); val b = (c and 255).toDouble()
                val l = 0.299 * r + 0.587 * g + 0.114 * b
                n++; sl += l; sl2 += l * l; sc += maxOf(r, g, b) - minOf(r, g, b); sr += r; sg += g; sb += b
                val mx = maxOf(r, g, b); val d = mx - minOf(r, g, b)
                if (d > 24) {
                    val hue = when (mx) { r -> ((g - b) / d).mod(6.0); g -> (b - r) / d + 2; else -> (r - g) / d + 4 } * 60
                    hues[(hue / (360.0 / HUE_BINS)).toInt().coerceIn(0, HUE_BINS - 1)] += 1.0; nh++
                }
                if (prev >= 0) { se += kotlin.math.abs(l - prev); ne++ }
                prev = l
                x += 2
            }
            y += 24
        }
        val m = sl / n
        if (nh > 0) for (i in hues.indices) hues[i] /= nh.toDouble()
        return Stats(m, kotlin.math.sqrt((sl2 / n - m * m).coerceAtLeast(0.0)), sc / n, sr / n, sg / n, sb / n, se / ne.coerceAtLeast(1), hues)
    }

    /** Applies [profile] the way the sheet does (save + live + effect list with the grade pass) while the clip plays. */
    private fun show(profile: PictureLook.Profile, p: ExoPlayer): Stats {
        PictureLook.save(ctx, profile, false, null)
        PictureLook.live.grade = PictureLook.resolve(profile)
        PictureLook.live.tuning = profile.tuning.clamped()
        // A 30 s clip of mid-saturation colours (the old 12 s colour-bar clip was already at full saturation, and
        // it ended at 0:11 and froze the picture, so every later control measured the same still frame).
        main { p.seekTo(1_000); dev.asfakul.yumeiro.ui.screens.video.applyEngineLevel(p, null, upscale = false, previewing = true) }
        SystemClock.sleep(1_500)
        log("GR28_CLARITY state=${main { p.playbackState }} pos=${main { p.currentPosition }}")
        // Two captures half a second apart, averaged: the clip moves, the grade doesn't.
        val a = stats(capture()); SystemClock.sleep(500); val b = stats(capture())
        return Stats((a.l + b.l) / 2, (a.sd + b.sd) / 2, (a.chroma + b.chroma) / 2, (a.r + b.r) / 2, (a.g + b.g) / 2, (a.b + b.b) / 2, (a.edge + b.edge) / 2,
            DoubleArray(HUE_BINS) { (a.hues[it] + b.hues[it]) / 2 })
    }

    @Test fun everyPictureControlChangesWhatIsOnScreen() {
        val f = File(ctx.cacheDir, "clarity_clip.mp4")
        inst.context.assets.open("clarity_mid_clip.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
        val uri = android.net.Uri.fromFile(f).toString()
        val first = CountDownLatch(1)
        val p = main {
            val pl = StreamMediaFactory.createPlayer(ctx, uri)
            scenario.scenario.onActivity { a ->
                surface = SurfaceView(a)
                a.setContentView(FrameLayout(a).apply { addView(surface, FrameLayout.LayoutParams(-1, -1)) })
            }
            pl.setVideoSurfaceView(surface)
            pl.addListener(object : Player.Listener { override fun onRenderedFirstFrame() { first.countDown() } })
            StreamMediaFactory.setMedia(pl, uri, title = "Clarity test · S1E1")
            pl.prepare(); pl.playWhenReady = true
            player = pl; pl
        }
        assertTrue("first frame", first.await(60, TimeUnit.SECONDS))
        SystemClock.sleep(1200)
        main { p.repeatMode = Player.REPEAT_MODE_ALL }
        PictureLook.setTitle(PictureLook.titleKey("Clarity test · S1E1"))

        var neutral = show(PictureLook.Profile(), p)
        assertTrue("the grade pass is in the chain while previewing", PictureChain.lastHadGrade)
        FirstRun.shot("gr28clar_neutral")
        log("GR28_CLARITY neutral: $neutral")
        val c = PictureLook.Controls()
        // name -> (controls/tuning, check against neutral)
        val cases = linkedMapOf<String, Pair<PictureLook.Profile, (Stats) -> Double>>(
            "Brightness +0.2" to (PictureLook.Profile(controls = c.copy(brightness = 0.2f)) to { s: Stats -> s.l - neutral.l }),
            "Brightness -0.2" to (PictureLook.Profile(controls = c.copy(brightness = -0.2f)) to { s: Stats -> neutral.l - s.l }),
            "Saturation 1.8" to (PictureLook.Profile(controls = c.copy(saturation = 1.8f)) to { s: Stats -> s.chroma - neutral.chroma }),
            "Saturation 0.2" to (PictureLook.Profile(controls = c.copy(saturation = 0.2f)) to { s: Stats -> neutral.chroma - s.chroma }),
            "Contrast 1.4" to (PictureLook.Profile(controls = c.copy(contrast = 1.4f)) to { s: Stats -> s.sd - neutral.sd }),
            "Contrast 0.6" to (PictureLook.Profile(controls = c.copy(contrast = 0.6f)) to { s: Stats -> neutral.sd - s.sd }),
            "Gamma 1.6" to (PictureLook.Profile(controls = c.copy(gamma = 1.6f)) to { s: Stats -> kotlin.math.abs(s.l - neutral.l) }),
            "Gamma 0.6" to (PictureLook.Profile(controls = c.copy(gamma = 0.6f)) to { s: Stats -> kotlin.math.abs(s.l - neutral.l) }),
            "Hue 90" to (PictureLook.Profile(controls = c.copy(hue = 90f)) to { s: Stats -> s.hueShift(neutral) }),
            "Depth 1.0" to (PictureLook.Profile(controls = c.copy(sharpness = 1f)) to { s: Stats -> (s.edge - neutral.edge) / neutral.edge.coerceAtLeast(0.1) * 50 }),
            "Filter mono" to (PictureLook.Profile(controls = c.copy(filter = PictureLook.VideoFilter.MONO)) to { s: Stats -> neutral.chroma - s.chroma }),
            "Filter sepia" to (PictureLook.Profile(controls = c.copy(filter = PictureLook.VideoFilter.SEPIA)) to { s: Stats -> (kotlin.math.abs(s.r - neutral.r) + kotlin.math.abs(s.g - neutral.g) + kotlin.math.abs(s.b - neutral.b)) / 2 }),
            "Filter vintage" to (PictureLook.Profile(controls = c.copy(filter = PictureLook.VideoFilter.VINTAGE)) to { s: Stats -> (kotlin.math.abs(s.r - neutral.r) + kotlin.math.abs(s.g - neutral.g) + kotlin.math.abs(s.b - neutral.b)) / 2 }),
            // r41 item 56: the three new controls and the Anime4K modes, measured the same way on real playback.
            "Shadows +1" to (PictureLook.Profile(controls = c.copy(shadows = 1f)) to { s: Stats -> s.l - neutral.l }),
            "Shadows -1" to (PictureLook.Profile(controls = c.copy(shadows = -1f)) to { s: Stats -> neutral.l - s.l }),
            "Vibrance +1" to (PictureLook.Profile(controls = c.copy(vibrance = 1f)) to { s: Stats -> s.chroma - neutral.chroma }),
            "Vibrance -1" to (PictureLook.Profile(controls = c.copy(vibrance = -1f)) to { s: Stats -> neutral.chroma - s.chroma }),
            "Warmth +1" to (PictureLook.Profile(controls = c.copy(warmth = 1f)) to { s: Stats -> (s.r - s.b) - (neutral.r - neutral.b) }),
            "Warmth -1" to (PictureLook.Profile(controls = c.copy(warmth = -1f)) to { s: Stats -> (neutral.r - neutral.b) - (s.r - s.b) }),
            "Mode A" to (PictureLook.Profile(mode = PictureLook.Mode.A) to { s: Stats -> kotlin.math.abs(s.edge - neutral.edge) / neutral.edge.coerceAtLeast(0.1) * 50 }),
            "Mode A full" to (PictureLook.Profile(mode = PictureLook.Mode.A, precision = PictureLook.Precision.FULL) to { s: Stats -> kotlin.math.abs(s.edge - neutral.edge) / neutral.edge.coerceAtLeast(0.1) * 50 }),
            "Mode B" to (PictureLook.Profile(mode = PictureLook.Mode.B) to { s: Stats -> kotlin.math.abs(s.edge - neutral.edge) / neutral.edge.coerceAtLeast(0.1) * 50 }),
            "Mode C" to (PictureLook.Profile(mode = PictureLook.Mode.C) to { s: Stats -> kotlin.math.abs(s.edge - neutral.edge) / neutral.edge.coerceAtLeast(0.1) * 50 }),
            "Grain 1.0" to (PictureLook.Profile(tuning = PictureLook.Tuning(grain = 1f)) to { s: Stats -> (s.edge - neutral.edge) / neutral.edge.coerceAtLeast(0.1) * 50 }),
        )
        val weak = mutableListOf<String>()
        cases.forEach { (name, case) ->
            var st = show(case.first, p)
            FirstRun.shot("gr28clar_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_"))
            var effect = case.second(st)
            log("GR28_CLARITY $name: effect=${"%.1f".format(effect)} $st")
            // The low-RAM emulator sometimes captures before the rebuilt effect chain reaches the surface, or the
            // neutral landed on a different frame of the moving clip. A weak reading is measured again (up to twice)
            // against a fresh neutral taken just before it; a control that really does nothing fails every attempt.
            var attempt = 1
            while (effect < 6.0 && attempt < 3) {
                attempt++
                neutral = show(PictureLook.Profile(), p)
                st = show(case.first, p)
                effect = case.second(st)
                log("GR28_CLARITY $name retry $attempt: effect=${"%.1f".format(effect)} $st neutral=$neutral")
            }
            // At least 6 levels (of 255) in the expected direction, or a 12 % change of edge energy.
            if (effect < 6.0) weak += "$name (effect ${"%.1f".format(effect)})"
        }
        // r41 item 56: Mode A on real playback for 4 s: no rebuffering, the picture keeps moving, dropped frames logged.
        show(PictureLook.Profile(mode = PictureLook.Mode.A), p)
        val before = main { p.videoDecoderCounters?.let { it.renderedOutputBufferCount to it.droppedBufferCount } } ?: (0 to 0)
        var notReady = 0
        repeat(8) { SystemClock.sleep(500); if (main { p.playbackState } != Player.STATE_READY) notReady++ }
        val after = main { p.videoDecoderCounters?.let { it.renderedOutputBufferCount to it.droppedBufferCount } } ?: (0 to 0)
        log("GR41_A4K_MODE rendered=${after.first - before.first} dropped=${after.second - before.second} notReady=$notReady")
        assertTrue("Mode A kept rendering (${after.first - before.first} frames in 4 s)", after.first - before.first > 20)
        assertEquals("Mode A never buffered", 0, notReady)
        assertTrue("controls with no visible effect on playback: $weak", weak.isEmpty())
        log("GR28_CLARITY_RESULT PASS")
    }
}
