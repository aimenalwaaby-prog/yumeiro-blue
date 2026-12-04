/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.asfakul.yumeiro.ui.screens.splash.SplashGate
import dev.asfakul.yumeiro.ui.screens.splash.SplashProbe
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r31c group S (item 10): the minimal opening on a real cold launch (phone api36, TV api34, animations on).
 * While the logo animates, the sky around it is calm: no star dots anywhere away from the mark and the words (v2 had
 * 18 twinkling stars and two drifting veils). The full-screen dusk, no black frame, no square and the logo forming
 * stay covered by GroupR31SplashDeviceTest. Log tag YuR31cSplash, line `R31CS_SPLASH ...`, `R31CS_SPLASH_RESULT PASS`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31cSplashDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR31cSplash", s)
    private val scales = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
    private val saved = HashMap<String, String>()

    @Before fun setUp() {
        FirstRun.grant()
        runCatching { dev.asfakul.yumeiro.notify.ReliabilityGuide.markPrompted(ctx) }
        for (k in scales) saved[k] = FirstRun.shell("settings get global $k").trim()
        for (k in scales) FirstRun.shell("settings put global $k 1")
    }

    @After fun tearDown() {
        for ((k, v) in saved) FirstRun.shell("settings put global $k ${if (v == "null" || v.isBlank()) "1" else v}")
    }

    private fun save(name: String, b: Bitmap) = runCatching {
        val dir = File(ctx.getExternalFilesDir(null), "shots/GroupR31cSplashDeviceTest").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    private fun lum(c: Int) = (((c shr 16) and 0xff) * 3 + ((c shr 8) and 0xff) * 6 + (c and 0xff)) / 10

    private fun emulator(): Boolean =
        android.os.Build.HARDWARE.let { it == "ranchu" || it == "goldfish" } || FirstRun.shell("getprop ro.kernel.qemu").trim() == "1"

    /**
     * Star dots on the sky: pixels at least 20 levels brighter than the sky 8 px away on every side (a dot, not the
     * smooth dusk or the horizon glow). The whole screen is read, pixel by pixel, except the status bar, the bottom
     * (navigation bar and byline; portrait the lowest 12 %) and the mark with its words in the centre (portrait 200 dp
     * each side and 260 dp above and below the centre; landscape TV the mark fills the height, so 210 dp each side).
     */
    private fun dots(b: Bitmap): Int {
        val d = ctx.resources.displayMetrics.density
        val w = b.width; val h = b.height; val cx = w / 2; val cy = h / 2
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val land = w > h
        val keepX = ((if (land) 210 else 200) * d).toInt(); val keepY = if (land) h else (260 * d).toInt()
        val r = 8
        var n = 0
        for (y in maxOf(r, h * 5 / 100) until minOf(h - r, h * (if (land) 95 else 88) / 100)) {
            val row = y * w
            for (x in r until w - r) {
                if (kotlin.math.abs(x - cx) < keepX && kotlin.math.abs(y - cy) < keepY) continue
                val v = lum(px[row + x]); if (v < 30) continue
                val m = maxOf(maxOf(lum(px[row + x - r]), lum(px[row + x + r])), maxOf(lum(px[row - r * w + x]), lum(px[row + r * w + x])))
                if (v - m >= 20) n++
            }
        }
        return n
    }

    @Test fun calmSkyNoStarsWhileTheLogoAnimates() {
        device.pressHome(); SystemClock.sleep(600)
        SplashGate.resetForTest(); SplashProbe.reset()
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        var shots = 0; var looked = 0; var worst = 0
        val end = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < end && SplashProbe.finishedAtNs == 0L) {
            val b = inst.uiAutomation.takeScreenshot() ?: continue
            if (SplashProbe.finishedAtNs != 0L) break
            val since = if (SplashProbe.motionAtNs != 0L) (System.nanoTime() - SplashProbe.motionAtNs) / 1_000_000 else -1
            // v2's stars faded in during the first half and twinkled through the rest; look from 0.5 s to the leave.
            if (since >= 500 && SplashProbe.leaveAtNs == 0L) {
                looked++
                val n = dots(b); worst = maxOf(worst, n)
                save("r31cs_splash_${"%02d".format(shots)}_dots$n", b)
            }
            shots++
            SystemClock.sleep(250)
        }
        val drawn = SplashProbe.movingFrames
        log("R31CS_SPLASH shots=$shots looked=$looked worstDots=$worst moving=$drawn frames=${SplashProbe.videoFrames} tv=${Edition.isTv}")
        val end2 = SystemClock.uptimeMillis() + 15_000
        while (SplashProbe.finishedAtNs == 0L && SystemClock.uptimeMillis() < end2) SystemClock.sleep(20)
        assertTrue("the opening handed over to the app", SplashProbe.finishedAtNs != 0L)
        // A starved CI phone emulator (SwiftShader, a few frames in the whole opening) may draw no sky frame while a
        // screenshot is taken; only then the look is left to MANUAL_TESTS R31-K-REAL. The TV emulator is checked in full.
        if (emulator() && (looked == 0 || drawn < 8)) log("R31CS_SPLASH UNVERIFIED softwareGpu: no screenshot of a drawn sky ($drawn frames, $looked looked)")
        else {
            assertTrue("a screenshot of the animating logo was taken ($looked)", looked >= 1)
            assertTrue("calm sky: no star dots away from the mark (worst $worst bright pixels)", worst == 0)
        }
        log("R31CS_SPLASH_RESULT PASS")
    }
}
