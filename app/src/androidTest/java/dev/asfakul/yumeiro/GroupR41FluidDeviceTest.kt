package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.FrameBlend
import dev.asfakul.yumeiro.player.PictureChain
import dev.asfakul.yumeiro.player.PictureLook
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import dev.asfakul.yumeiro.ui.motion.FluidMotion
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
import java.util.concurrent.atomic.AtomicReference

/**
 * r41 item 61 on a real emulator: the screen is read from the real display; with Motion smoothing 60 fps a 30 fps clip
 * gets one in-between frame per real frame through Media3's effect pipeline, plays without rebuffering, the frames
 * keep coming, Media3's own frame-rate pinning is off while interpolating, and Off removes the pass again.
 * Log tag YuFluid; GR41_FLUID_RESULT PASS is the evidence.
 */
@RunWith(AndroidJUnit4::class)
class GroupR41FluidDeviceTest {
    companion object { @JvmStatic @org.junit.BeforeClass fun grantFirst() = FirstRun.grant() }
    @get:Rule val hang = HangDumpRule()
    @get:Rule val scenario = ActivityScenarioRule(MainActivity::class.java)
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var player: ExoPlayer? = null
    private fun log(s: String) = Log.w("YuFluid", s)
    private fun <T> main(block: () -> T): T { val r = AtomicReference<T>(); inst.runOnMainSync { r.set(block()) }; return r.get() }

    @Before fun setUp() { PictureLook.init(ctx); PictureLook.resetAll(ctx) }
    @After fun tearDown() { main { player?.release() }; PictureLook.resetAll(ctx); PictureLook.resetForTests(); FluidMotion.setVideoTarget(null) }

    @Test fun screenIsReadAndSmoothingAddsInBetweenFrames() {
        val screen = FluidMotion.screen.value
        log("GR41_FLUID screen=$screen decision=${FluidMotion.decision.value}")
        assertTrue("display rates read from the real display: $screen", screen.rates.isNotEmpty() && screen.currentHz >= 30f)

        val f = File(ctx.cacheDir, "fluid_clip.mp4")
        inst.context.assets.open("clarity_mid_clip.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
        val uri = android.net.Uri.fromFile(f).toString()
        val first = CountDownLatch(1)
        val title = "Fluid test · S1E1"
        PictureLook.setTitle(PictureLook.titleKey(title))
        PictureLook.save(ctx, PictureLook.Profile(interp = PictureLook.Interp.FPS60, intensity = PictureLook.Intensity.HIGH), false, null)
        val p = main {
            val pl = StreamMediaFactory.createPlayer(ctx, uri)
            var sv: SurfaceView? = null
            scenario.scenario.onActivity { a -> sv = SurfaceView(a); a.setContentView(FrameLayout(a).apply { addView(sv, FrameLayout.LayoutParams(-1, -1)) }) }
            pl.setVideoSurfaceView(sv)
            pl.addListener(object : Player.Listener { override fun onRenderedFirstFrame() { first.countDown() } })
            StreamMediaFactory.setMedia(pl, uri, title = title)
            pl.repeatMode = Player.REPEAT_MODE_ALL
            pl.prepare(); pl.playWhenReady = true
            player = pl; pl
        }
        assertTrue("first frame", first.await(60, TimeUnit.SECONDS))
        main { dev.asfakul.yumeiro.ui.screens.video.applyEngineLevel(p, null, upscale = false) }
        SystemClock.sleep(2_000)
        assertEquals("target rate while smoothing", minOf(60f, screen.maxHz), PictureChain.lastMotionHz)
        assertEquals("Media3 frame-rate pinning off while smoothing", C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF, main { p.videoChangeFrameRateStrategy })
        val out0 = FrameBlend.outputFrames; val mid0 = FrameBlend.blendedFrames
        val pos0 = main { p.currentPosition }
        var notReady = 0
        repeat(10) { SystemClock.sleep(500); if (main { p.playbackState } != Player.STATE_READY) notReady++ }
        val out = FrameBlend.outputFrames - out0; val mid = FrameBlend.blendedFrames - mid0
        val pos = main { p.currentPosition } - pos0
        log("GR41_FLUID 5s: output=$out inBetween=$mid real=${out - mid} posAdvance=$pos notReady=$notReady")
        assertEquals("never buffered while smoothing", 0, notReady)
        assertTrue("playback moved (${pos} ms)", pos > 3_000 || pos < 0)
        assertTrue("real frames kept coming ($out)", out - mid > 60)
        assertTrue("one in-between frame per real frame at 30 → 60 fps (in-between $mid, real ${out - mid})", mid >= (out - mid) * 0.8)

        PictureLook.save(ctx, PictureLook.Profile(interp = PictureLook.Interp.OFF), false, null)
        main { dev.asfakul.yumeiro.ui.screens.video.applyEngineLevel(p, null, upscale = false) }
        SystemClock.sleep(1_500)
        val midOff = FrameBlend.blendedFrames
        SystemClock.sleep(2_000)
        log("GR41_FLUID off: inBetween added=${FrameBlend.blendedFrames - midOff} strategy=${main { p.videoChangeFrameRateStrategy }}")
        assertEquals("Off: no in-between frames", 0L, FrameBlend.blendedFrames - midOff)
        assertEquals("Off: Media3 seamless frame-rate matching back", C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS, main { p.videoChangeFrameRateStrategy })
        log("GR41_FLUID_RESULT PASS")
    }
}
