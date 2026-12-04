/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import dev.asfakul.yumeiro.ui.screens.splash.SplashGate
import dev.asfakul.yumeiro.ui.screens.splash.SplashProbe
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * r28 item 10 on the device, real cold launches: the opening is a video (a TextureView is on screen while it plays),
 * it moves, and it looks the same in a light and a dark theme (the sky around the mark is the same night sky; before,
 * the light theme opened on its cream page colour). Log tag YuR28Splash; R28_SPLASH_RESULT_<x> PASS; shots r28_splash_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR28SplashVideoDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR28Splash", s)
    /** r31 K: the sky is Yumeiro's dusk now (plum and aurora reach about 100), still far from a light page (246). */
    private val SKY_MAX = 140
    private val scales = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
    private val saved = HashMap<String, String>()
    private var savedMode: ThemeMode? = null

    @Before fun setUp() {
        FirstRun.grant()
        runCatching { dev.asfakul.yumeiro.notify.ReliabilityGuide.markPrompted(ctx) }
        for (k in scales) saved[k] = FirstRun.shell("settings get global $k").trim()
        for (k in scales) FirstRun.shell("settings put global $k 1")
        ThemeSettings.init(ctx); savedMode = ThemeSettings.mode.value
    }

    @After fun tearDown() {
        for ((k, v) in saved) FirstRun.shell("settings put global $k ${if (v == "null" || v.isBlank()) "1" else v}")
        savedMode?.let { ThemeSettings.setMode(ctx, it) }
    }

    private fun save(name: String, b: Bitmap) = runCatching {
        val dir = File(ctx.getExternalFilesDir(null), "shots/GroupR28SplashVideoDeviceTest").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 70, it) }
    }

    private fun launch() {
        device.pressHome(); SystemClock.sleep(600)
        SplashGate.resetForTest(); SplashProbe.reset()
        ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    private fun waitFor(what: String, ms: Long, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (ok()) return; SystemClock.sleep(10) }
        throw AssertionError("timed out waiting for $what")
    }

    private fun textureViews(): Int {
        var n = 0
        inst.runOnMainSync {
            val a: Activity? = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
            fun walk(v: View) { if (v is TextureView && v.isShown) n++; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
            a?.window?.decorView?.let { walk(it) }
        }
        return n
    }

    /** The sky beside the mark: left and right edge, a third and two thirds down (away from the words and bars). */
    private fun sky(b: Bitmap): IntArray {
        val pts = listOf(b.width / 16 to b.height / 3, b.width * 15 / 16 to b.height / 3, b.width / 16 to b.height * 2 / 3, b.width * 15 / 16 to b.height * 2 / 3)
        return pts.map { (x, y) -> b.getPixel(x, y).let { c -> maxOf((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff) } }.toIntArray()
    }

    private fun centre(b: Bitmap): Long {
        val cx = b.width / 2; val cy = b.height / 2; val r = minOf(b.width, b.height) / 4
        var h = 1125899906842597L
        var y = cy - r
        while (y < cy + r) { var x = cx - r; while (x < cx + r) { h = 31 * h + (b.getPixel(x, y) and 0xF0F0F0); x += 6 }; y += 6 }
        return h
    }

    private fun emulator(): Boolean =
        android.os.Build.HARDWARE.let { it == "ranchu" || it == "goldfish" } || FirstRun.shell("getprop ro.kernel.qemu").trim() == "1"

    private class Seen(val skyMax: Int, val textures: Int, val distinct: Int, val shots: Int, val drawn: Int)

    private fun open(label: String, mode: ThemeMode): Seen {
        ThemeSettings.setMode(ctx, mode)
        launch()
        waitFor("the splash", 30_000) { SplashProbe.shownAtNs != 0L }
        var skyMax = 0; var tex = 0; val sigs = HashSet<Long>(); var shots = 0
        val end = SystemClock.uptimeMillis() + 6_000
        while (SystemClock.uptimeMillis() < end && SplashProbe.finishedAtNs == 0L) {
            tex = maxOf(tex, textureViews())
            val b = inst.uiAutomation.takeScreenshot() ?: continue
            if (SplashProbe.finishedAtNs != 0L) break
            skyMax = maxOf(skyMax, sky(b).max()); sigs += centre(b)
            if (shots % 3 == 0) save("r28_splash_${label}_${"%02d".format(shots)}", b)
            shots++
        }
        log("R28SPLASH $label sky=$skyMax textures=$tex distinct=${sigs.size} shots=$shots moving=${SplashProbe.movingFrames}")
        waitFor("the splash to finish", 15_000) { SplashProbe.finishedAtNs != 0L }
        SystemClock.sleep(800)
        inst.uiAutomation.takeScreenshot()?.let { save("r28_splash_${label}_after", it) }
        return Seen(skyMax, tex, sigs.size, shots, SplashProbe.movingFrames)
    }

    @Test fun a_lightThemeOpensOnTheSameSkyAsAVideo() {
        val s = open("light", ThemeMode.LIGHT)
        assertTrue("too few screenshots (${s.shots})", s.shots >= 3)
        assertTrue("the opening is a video (a TextureView on screen), saw ${s.textures}", s.textures >= 1)
        assertTrue("a light theme opens on the fixed night sky, not its page colour (brightest sky pixel ${s.skyMax})", s.skyMax <= SKY_MAX)
        // Run 46187473053 (api36, SwiftShader): screenshots took 2 s each, so only 3 fit in the opening; two different
        // centres out of three is then the most a moving clip can show.
        // r31c S: the sky is calm now (no twinkling stars), so on a starved CI phone emulator (SwiftShader, fewer than 8
        // frames drawn in the whole opening: api36 run 46978625650 drew 2 clip frames) the centre can't change across
        // the screenshots. Only there motion is left to the TV run, GroupB17SplashDeviceTest a and MANUAL_TESTS
        // R31C-M-SPLASH-REAL; anywhere else it must show.
        if (emulator() && s.drawn < 8) log("R28SPLASH UNVERIFIED-MOTION softwareGpu: ${s.drawn} frames drawn, ${s.distinct} centres")
        else assertTrue("the opening moved (${s.distinct} different centre frames of ${s.shots})", s.distinct >= (if (s.shots < 5) 2 else 3))
        log("R28_SPLASH_RESULT_A PASS")
    }

    @Test fun b_darkThemeLooksTheSame() {
        val s = open("dark", ThemeMode.DARK)
        assertTrue("too few screenshots (${s.shots})", s.shots >= 3)
        assertTrue("the opening is a video, saw ${s.textures}", s.textures >= 1)
        assertTrue("a dark theme opens on the same sky (brightest sky pixel ${s.skyMax})", s.skyMax <= SKY_MAX)
        log("R28_SPLASH_RESULT_B PASS")
    }
}
