/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.backup.Restart
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession
import dev.asfakul.yumeiro.ui.screens.splash.SplashGate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 37: with several profiles the app opened on "Who's watching?" and the logo only showed after a pick
 * (and only when the pick restarted the app). Now a cold start is: opening logo → "Who's watching?" → the app,
 * and the logo never plays a second time after the pick.
 *  a three profiles, pick the current one: the logo is on screen before the gate, the gate is not composed while
 *    the logo is up, and after the pick no logo shows again.
 *  b pick another profile (restart): the next process opens straight in, without the gate and without the logo.
 * Log tag YuGateSplash.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28GateSplashDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val compose = createEmptyComposeRule()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private var scenario: ActivityScenario<MainActivity>? = null
    private val added = mutableListOf<String>()
    private fun log(s: String) = Log.i("YuGateSplash", s)
    /** Real time passes on the device; the compose test clock (effects' delay, e.g. the still opening's hold with
     *  animations off) follows it, as on a phone without a test rule. */
    private fun sleep(ms: Long) { Thread.sleep(ms); runCatching { compose.mainClock.advanceTimeBy(ms) } }
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(what: String, ms: Long, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (ok()) return; sleep(50) }
        if (!ok()) throw AssertionError("timed out after $ms ms: $what · splash ${dev.asfakul.yumeiro.ui.screens.splash.SplashProbe.dump()} · splashUp=${has("splash_screen_root")}")
    }

    /** A new process starts with no gate passed and no logo played (each process is a cold start). */
    private fun freshProcessState() {
        ProfileSession.chosen.value = false
        SplashGate.resetForTest()
        dev.asfakul.yumeiro.ui.screens.splash.SplashProbe.reset()
        ProfileSession::class.java.getDeclaredField("passedGate").apply { isAccessible = true }.setBoolean(ProfileSession, false)
    }

    @Before fun setUp() {
        FirstRun.grant()
        Profiles.select(ctx, Profiles.DEFAULT)
        repeat(2) { i -> added += Profiles.add(ctx, "Gate$i", dev.asfakul.yumeiro.ui.theme.AccentTone.values()[i % dev.asfakul.yumeiro.ui.theme.AccentTone.values().size]).id }
        assertTrue("three profiles", Profiles.all(ctx).size >= 3)
    }

    @After fun tearDown() {
        Restart.testHook = null
        runCatching { scenario?.close() }
        Profiles.select(ctx, Profiles.DEFAULT)
        added.forEach { runCatching { Profiles.remove(ctx, it) } }
    }

    @Test fun a_logoFirstThenWhoIsWatchingThenTheAppWithoutASecondLogo() {
        freshProcessState()
        val t0 = SystemClock.uptimeMillis()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        var splashAt = -1L; var gateAt = -1L; var bothWhileLogoFull = 0
        val end = t0 + 30_000
        while (SystemClock.uptimeMillis() < end && gateAt < 0) {
            val s = has("splash_screen_root"); val g = has("profile_gate")
            val now = SystemClock.uptimeMillis() - t0
            if (s && splashAt < 0) splashAt = now
            if (g && gateAt < 0) gateAt = now
            // The gate composes only when the logo has finished (its page colour then fades over the gate).
            if (s && g && dev.asfakul.yumeiro.ui.screens.splash.SplashProbe.finishedAtNs == 0L) bothWhileLogoFull++
            if (now / 1000 != (now - 40) / 1000) log("GATE_SPLASH_A t=$now s=$s g=$g ${dev.asfakul.yumeiro.ui.screens.splash.SplashProbe.dump()}")
            sleep(40)
        }
        log("GATE_SPLASH_A splashAt=$splashAt gateAt=$gateAt overlap=$bothWhileLogoFull")
        assertTrue("the logo never showed before Who's watching (splashAt=$splashAt gateAt=$gateAt)", splashAt >= 0)
        assertTrue("Who's watching never came after the logo · ${dev.asfakul.yumeiro.ui.screens.splash.SplashProbe.dump()}", gateAt >= 0)
        assertTrue("Who's watching came before the logo (splashAt=$splashAt gateAt=$gateAt)", splashAt <= gateAt)
        assertEquals("the gate was composed under a playing logo", 0, bothWhileLogoFull)
        waitFor("the logo to go", 15_000) { !has("splash_screen_root") }
        compose.onAllNodesWithTag("profile_pick_${Profiles.DEFAULT}", true)[0].performClick()
        compose.waitForIdle()
        waitFor("the app after the pick", 30_000) { !has("profile_gate") }
        var second = false
        val until = SystemClock.uptimeMillis() + 5_000
        while (SystemClock.uptimeMillis() < until) { if (has("splash_screen_root")) second = true; sleep(50) }
        log("GATE_SPLASH_A second=$second")
        assertTrue("the logo played again after Who's watching", !second)
        log("GATE_SPLASH_A_RESULT PASS")
    }

    @Test fun b_pickAnotherProfileRestartsStraightInWithoutTheLogo() {
        freshProcessState()
        var restarted = false
        Restart.testHook = { restarted = true }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("Who's watching", 30_000) { has("profile_gate") }
        waitFor("the logo to go", 15_000) { !has("splash_screen_root") }
        compose.onAllNodesWithTag("profile_pick_${added[0]}", true)[0].performClick()
        compose.waitForIdle()
        waitFor("the restart request", 15_000) { restarted }
        assertEquals(added[0], Profiles.currentId(ctx))
        runCatching { scenario?.close() }
        // The next process.
        freshProcessState()
        restarted = false
        scenario = ActivityScenario.launch(MainActivity::class.java)
        var logo = false; var gate = false
        val until = SystemClock.uptimeMillis() + 6_000
        while (SystemClock.uptimeMillis() < until) { if (has("splash_screen_root")) logo = true; if (has("profile_gate")) gate = true; sleep(50) }
        log("GATE_SPLASH_B logo=$logo gate=$gate chosen=${ProfileSession.chosen.value}")
        assertTrue("the restart into the picked profile showed Who's watching again", !gate && ProfileSession.chosen.value)
        assertTrue("the restart into the picked profile played the logo again", !logo)
        log("GATE_SPLASH_B_RESULT PASS")
    }
}
