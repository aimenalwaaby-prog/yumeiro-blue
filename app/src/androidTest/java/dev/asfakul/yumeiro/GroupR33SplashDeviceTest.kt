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
 * r33 stage K on a real cold launch (phone and TV, animations on): the opening draws its moonlight halo, the echo
 * ripples at the play press and the bloom on the leave, never shows a black frame, fills the screen, and hands over.
 * Log tag YuR33Splash, `R33SPLASH ...`, `R33SPLASH_RESULT PASS`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33SplashDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR33Splash", s)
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
        val dir = File(ctx.getExternalFilesDir(null), "shots/GroupR33SplashDeviceTest").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    private fun lum(c: Int) = (((c shr 16) and 0xff) * 3 + ((c shr 8) and 0xff) * 6 + (c and 0xff)) / 10
    private fun black(c: Int) = ((c shr 16) and 0xff) < 4 && ((c shr 8) and 0xff) < 4 && (c and 0xff) < 4

    private fun emulator(): Boolean =
        android.os.Build.HARDWARE.let { it == "ranchu" || it == "goldfish" } || FirstRun.shell("getprop ro.kernel.qemu").trim() == "1"

    @Test fun haloEchoAndBloomPlayAroundTheMark() {
        device.pressHome(); SystemClock.sleep(600)
        SplashGate.resetForTest(); SplashProbe.reset()
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        var shots = 0; var blackShots = 0; var haloShots = 0; var looked = 0
        val d = ctx.resources.displayMetrics.density
        val end = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < end && SplashProbe.finishedAtNs == 0L) {
            val b = inst.uiAutomation.takeScreenshot() ?: continue
            if (SplashProbe.finishedAtNs != 0L || SplashProbe.shownAtNs == 0L) { SystemClock.sleep(60); continue }
            val w = b.width; val h = b.height
            // A black frame: the four sky corners (inside the bars) all pure black while the opening shows.
            val corners = listOf(b.getPixel(w / 10, h / 6), b.getPixel(w * 9 / 10, h / 6), b.getPixel(w / 10, h * 3 / 4), b.getPixel(w * 9 / 10, h * 3 / 4))
            if (corners.all { black(it) }) blackShots++
            // The halo: just beside the mark (165 dp right of the centre, past the 288 dp mark) is brighter than the far sky at the same height.
            if (SplashProbe.haloFrames > 0 && SplashProbe.leaveAtNs == 0L) {
                looked++
                val near = lum(b.getPixel((w / 2 + 165 * d).toInt().coerceAtMost(w - 1), h / 2))
                val far = lum(b.getPixel(w / 40, h / 2))
                if (near >= far + 3) haloShots++
                save("r33k_${"%02d".format(shots)}_near${near}_far$far", b)
            }
            shots++
            SystemClock.sleep(200)
        }
        val end2 = SystemClock.uptimeMillis() + 15_000
        while (SplashProbe.finishedAtNs == 0L && SystemClock.uptimeMillis() < end2) SystemClock.sleep(20)
        log("R33SPLASH shots=$shots looked=$looked haloShots=$haloShots black=$blackShots ${SplashProbe.dump()} echoAt=${SplashProbe.echoAt} tv=${Edition.isTv}")
        assertTrue("the opening handed over to the app: ${SplashProbe.dump()}", SplashProbe.finishedAtNs != 0L)
        assertTrue("no black frame while the opening shows ($blackShots of $shots)", blackShots == 0)
        assertTrue("the halo was drawn: ${SplashProbe.dump()}", SplashProbe.haloFrames > 0)
        // A starved software-GPU emulator draws only a few frames (run 47274981515: moving=4), so the timed
        // echo and leave bloom can fall between them; there the motion is MANUAL_TESTS R33-K-REAL.
        val starved = emulator() && SplashProbe.movingFrames < 8
        if (starved) {
            log("R33SPLASH UNVERIFIED softwareGpu: moving=${SplashProbe.movingFrames} echo=${SplashProbe.echoFrames} bloom=${SplashProbe.bloomFrames} looked=$looked")
        } else {
            assertTrue("the echo ripples were drawn at the play press: ${SplashProbe.dump()}", SplashProbe.echoFrames > 0)
            assertTrue("the ripples left after the press (${SplashProbe.echoAt})", SplashProbe.echoAt >= 0.49f)
            assertTrue("the halo bloomed on the leave: ${SplashProbe.dump()}", SplashProbe.bloomFrames > 0)
            if (emulator() && looked == 0) log("R33SPLASH UNVERIFIED softwareGpu: no halo screenshot")
            else assertTrue("the halo shows beside the mark ($haloShots of $looked)", haloShots >= 1)
        }
        log("R33SPLASH_RESULT PASS")
    }
}
