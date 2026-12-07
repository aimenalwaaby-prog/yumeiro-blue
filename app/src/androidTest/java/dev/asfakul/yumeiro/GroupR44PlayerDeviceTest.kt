/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.DecoderFaults
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * r39 item 44: one automatic player, no profiles. A plain website link served by a local server:
 *  a: the picture freezes once with the clock stopped (debug fault: the video renderer stops being ready) → the
 *     player nudges by itself and plays on, no error, no hand-picked profile.
 *  b: the freeze lasts until the source is reopened → the player reopens it by itself and plays on.
 *  c: the host refuses any request with a Referer (403) → the player retries without one by itself and plays; no
 *     "Access denied" toast and no "Open it as" profile row on the watch page.
 * Log tag YuR44; R44_<x>_RESULT PASS lines are the evidence.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR44PlayerDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR44", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private lateinit var server: MockWebServer
    private val referers = CopyOnWriteArrayList<String?>()
    @Volatile private var refuseReferer = false

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val ref = request.headers["Referer"]
                referers += ref
                if (refuseReferer && ref != null) return MockResponse.Builder().code(403).body("hot-link refused").build()
                return MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Content-Length", clip.size.toString()).body(Buffer().write(clip)).build()
            }
        }
        server.start()
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        DecoderFaults.froze.set(0)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        DecoderFaults.mode = DecoderFaults.Mode.NONE
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { server.close() }
    }

    private fun position(): Long { var p = -1L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }
    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        // The player's one-second watches run on the compose clock; move it with real time (never faster) while waiting.
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            Thread.sleep(1_000)
            runCatching { rule.mainClock.advanceTimeBy(1_000) }
        }
        if (!ok) FirstRun.shot("r44_${what.replace(' ', '_')}")
        assertTrue("$what (after ${ms} ms) · pos=${position()} froze=${DecoderFaults.froze.get()} playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun logs(): String = FirstRun.shell("logcat -d -s VideoPlayer:*").lines().filter { "r39-44" in it }.takeLast(6).joinToString(" | ")

    private fun open(name: String, referer: Boolean) {
        val media = server.url("/media/$name.mp4").toString()
        val page = server.url("/watch/$name.html").toString()
        FirstRun.shell("logcat -c") // each case reads only its own player steps
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = media, title = "R44 $name", referer = if (referer) page else null, pageUrl = page)) }
    }

    private fun frozeThenPlaysOn(case: String) {
        wait("the picture froze (fault)", 40_000) { DecoderFaults.froze.get() > 0 }
        val frozenAt = position()
        log("$case frozen at $frozenAt ms")
        // The clock must move again well past the freeze point without anyone touching the screen.
        wait("playback moved on past the freeze by itself", 45_000) { position() >= DecoderFaults.FREEZE_AT_US / 1000 + 3_000 }
        val err = PlaybackDiagnostics.state.value.error
        log("$case pos=${position()} error=$err steps=${logs()}")
        assertTrue("no error card: $err", err == null)
        assertTrue("no profile picker", !has("stream_server_mode") && !hasText("Open it as"))
    }

    @Test fun a_frozenClockIsNudgedAndPlaysOn() {
        DecoderFaults.mode = DecoderFaults.Mode.FREEZE_ONCE
        open("freeze-once", referer = true)
        frozeThenPlaysOn("a")
        assertTrue("the nudge step ran: ${logs()}", "nudge" in logs())
        log("R44_A_RESULT PASS")
    }

    @Test fun b_frozenUntilReopenIsReopenedAndPlaysOn() {
        DecoderFaults.mode = DecoderFaults.Mode.FREEZE_UNTIL_REOPEN
        open("freeze-reopen", referer = true)
        frozeThenPlaysOn("b")
        assertTrue("the reopen step ran: ${logs()}", "reopen" in logs())
        log("R44_B_RESULT PASS")
    }

    @Test fun c_refererRefusedRetriesWithoutAndPlays() {
        refuseReferer = true
        open("no-referer", referer = true)
        wait("first frame without a referer", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
        val asked = referers.toList()
        log("c referers=${asked.map { it?.let { "page" } ?: "none" }} steps=${logs()}")
        assertTrue("the first request carried the page referer", asked.firstOrNull() != null)
        assertTrue("a later request went without one", asked.any { it == null })
        assertTrue("no Access denied toast", !hasText("Access denied"))
        assertTrue("no profile picker", !has("stream_server_mode") && !hasText("Open it as"))
        log("R44_C_RESULT PASS")
    }
}
