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

    /** Mean absolute channel difference (0..255) over a grid of samples, plus the largest one. */
    private fun diff(a: Bitmap, b: Bitmap): Pair<Double, Int> {
        var sum = 0L; var n = 0; var max = 0
        val stepX = (a.width / 48).coerceAtLeast(1); val stepY = (a.height / 48).coerceAtLeast(1)
        var y = 0
        while (y < a.height) {
            var x = 0
            while (x < a.width) {
                val p = a.getPixel(x, y); val q = b.getPixel(x, y)
                for (sh in intArrayOf(16, 8, 0)) {
                    val d = kotlin.math.abs(((p shr sh) and 255) - ((q shr sh) and 255))
                    sum += d; n++; if (d > max) max = d
                }
                x += stepX
            }
            y += stepY
        }
        return (sum.toDouble() / n.coerceAtLeast(1)) to max
    }

    /** Applies [profile] the way the sheet does (save + live + rebuild with the grade pass), redraws the paused frame. */
    private fun show(profile: PictureLook.Profile, p: ExoPlayer, at: Long): Bitmap {
        PictureLook.save(ctx, profile, false, null)
        PictureLook.live.grade = PictureLook.resolve(profile)
        PictureLook.live.tuning = profile.tuning.clamped()
        main {
            dev.asfakul.yumeiro.ui.screens.video.applyEngineLevel(p, null, upscale = false, previewing = true)
            p.seekTo(at)
        }
        val until = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < until && main { p.playbackState } != Player.STATE_READY) SystemClock.sleep(50)
        SystemClock.sleep(900)
        return capture()
    }

    @Test fun everyPictureControlChangesWhatIsOnScreen() {
        val f = File(ctx.cacheDir, "clarity_clip.mp4")
        inst.context.assets.open("yumeiro_test_clip.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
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
        val at = main { p.playWhenReady = false; p.currentPosition }
        PictureLook.setTitle(PictureLook.titleKey("Clarity test · S1E1"))

        val neutral = show(PictureLook.Profile(), p, at)
        assertTrue("the grade pass is in the chain while previewing", PictureChain.lastHadGrade)
        FirstRun.shot("gr28clar_neutral")
        val again = show(PictureLook.Profile(), p, at)
        val noise = diff(neutral, again).first
        log("neutral vs neutral: mean=${"%.2f".format(noise)}")

        val c = PictureLook.Controls()
        val cases = linkedMapOf(
            "Brightness +0.2" to c.copy(brightness = 0.2f),
            "Brightness -0.2" to c.copy(brightness = -0.2f),
            "Saturation 1.8" to c.copy(saturation = 1.8f),
            "Saturation 0.2" to c.copy(saturation = 0.2f),
            "Contrast 1.4" to c.copy(contrast = 1.4f),
            "Contrast 0.6" to c.copy(contrast = 0.6f),
            "Gamma 1.6" to c.copy(gamma = 1.6f),
            "Gamma 0.6" to c.copy(gamma = 0.6f),
            "Hue 90" to c.copy(hue = 90f),
            "Sharpness 1.0" to c.copy(sharpness = 1f),
            "Filter mono" to c.copy(filter = PictureLook.VideoFilter.MONO),
            "Filter sepia" to c.copy(filter = PictureLook.VideoFilter.SEPIA),
            "Filter vintage" to c.copy(filter = PictureLook.VideoFilter.VINTAGE),
        )
        val weak = mutableListOf<String>()
        cases.forEach { (name, controls) ->
            val shot = show(PictureLook.Profile(controls = controls), p, at)
            FirstRun.shot("gr28clar_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_"))
            val (mean, max) = diff(neutral, shot)
            log("GR28_CLARITY $name: mean=${"%.2f".format(mean)} max=$max")
            // Sharpness only touches edges, so its mean is small by design; its largest change must still be visible.
            val visible = if (name.startsWith("Sharpness")) max >= 12 else mean >= noise + 3.0
            if (!visible) weak += "$name (mean ${"%.2f".format(mean)}, max $max)"
        }
        // Grain is in the Filter section (Anime4K) but goes through the same grade pass.
        val grain = show(PictureLook.Profile(tuning = PictureLook.Tuning(grain = 1f)), p, at)
        val g = diff(neutral, grain)
        log("GR28_CLARITY Grain 1.0: mean=${"%.2f".format(g.first)} max=${g.second}")
        if (g.second < 8) weak += "Grain (max ${g.second})"
        assertTrue("controls with no visible effect on playback: $weak", weak.isEmpty())
        log("GR28_CLARITY_RESULT PASS")
    }
}
