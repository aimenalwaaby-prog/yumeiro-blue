/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * r46 Q3 on a real emulator (owner: "while playing a stream, on opening it gets stuck on a frame and never plays; the
 * user must close the player and play it again"). An extension's only source shows its first frame, then its server
 * goes silent with the connection left open. Before: 25 s of a frozen frame, then a hand-over that found no other
 * source, then nothing, forever. Now: after 8 s the same source is reopened on a new connection at the same place and
 * plays on, with no error card and nobody touching the screen.
 *
 * A local HTTP server: the first connection sends the headers and 20 % of the 12 s clip (about 2.4 s), then silence;
 * later connections answer Range requests normally. Other sources are off so the extension's link is the only one.
 * Log tag YuR46Stall; R46_Q3_RESULT PASS is the evidence.
 */
@RunWith(AndroidJUnit4::class)
class GroupR46StallDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR46Stall", s)

    private lateinit var clip: ByteArray
    private lateinit var server: ServerSocket
    private val connections = AtomicInteger(0)
    @Volatile private var running = true
    private var hubWasOn = true

    private class OneSource(base: String) : MainAPI() {
        override var name = "YuStall Opening"
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("R46 opening stall", url, TvType.Movie, "$mainUrl/v/")
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            callback(newExtractorLink("Only", "Only", data + "open.mp4") { quality = Qualities.P720.value })
            return true
        }
    }

    @Before fun setUp() {
        clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = ServerSocket(0)
        thread(isDaemon = true, name = "r46-stall-server") {
            while (running) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                val n = connections.incrementAndGet()
                thread(isDaemon = true) { serve(s, first = n == 1) }
            }
        }
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.OFF)
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value
        if (hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        running = false
        runCatching { rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() } }
        SourceHub.remove(BRIDGE)
        if (dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value != hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, hubWasOn)
        OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd))
        runCatching { server.close() }
    }

    private fun serve(s: Socket, first: Boolean) = runCatching {
        s.use {
            val reader = s.getInputStream().bufferedReader()
            val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            if (lines.firstOrNull()?.startsWith("GET") != true) return@use
            val range = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("=")?.substringBefore("-")?.trim()?.toLongOrNull()
            val from = (range ?: 0L).toInt().coerceIn(0, clip.size)
            val out = s.getOutputStream()
            val status = if (range != null) "206 Partial Content" else "200 OK"
            val head = buildString {
                append("HTTP/1.1 $status\r\nContent-Type: video/mp4\r\nAccept-Ranges: bytes\r\n")
                append("Content-Length: ${clip.size - from}\r\n")
                if (range != null) append("Content-Range: bytes $from-${clip.size - 1}/${clip.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(head.toByteArray()); out.flush()
            if (first) {
                val n = (clip.size / 5).coerceAtMost(clip.size - from)
                out.write(clip, from, n); out.flush()
                log("connection 1: sent $n of ${clip.size} bytes from $from, now silent")
                while (running && !s.isClosed) Thread.sleep(500)
            } else {
                out.write(clip, from, clip.size - from); out.flush()
                log("connection ${connections.get()}: range $from → ${clip.size - from} bytes")
            }
        }
    }

    private fun position(): Long { var p = -1L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }
    private fun steps(): String = FirstRun.shell("logcat -d -s VideoPlayer:*").lines().filter { "r46-q3" in it || "R28-05" in it || "r41-58" in it }.takeLast(6).joinToString(" | ")
    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            Thread.sleep(1_000)
            runCatching { rule.mainClock.advanceTimeBy(1_000) }
        }
        if (!ok) FirstRun.shot("r46_stall_${what.replace(' ', '_')}")
        assertTrue("$what (after $ms ms) · pos=${position()} connections=${connections.get()} phase=${OnlineSession.state.value?.phase} playback=${PlaybackDiagnostics.state.value} · ${steps()} · ${FirstRun.onScreen(rule)}", ok)
    }

    @Test fun a_extensionStreamStuckOnAFrameAtOpeningRecoversByItself() {
        FirstRun.shell("logcat -c")
        val base = "http://127.0.0.1:${server.localPort}"
        val api = OneSource(base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        val detail = runBlocking { OnlineRepository.load(api, "$base/title/stall") }
        rule.runOnUiThread { OnlineSession.play(ctx, detail) }
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        FirstRun.shot("r46_stall_open")
        // The bytes stop at about 2.4 s. A person gives up and closes the player within ~20 s; Yumeiro must be past 5 s by then.
        wait("played on past the opening stall by itself", 20_000) { position() >= 5_000L }
        FirstRun.shot("r46_stall_recovered")
        val err = PlaybackDiagnostics.state.value.error
        val s = steps()
        log("pos=${position()} connections=${connections.get()} error=$err steps=$s")
        assertTrue("the r46-q3 reopen step ran: $s", "r46-q3" in s)
        assertTrue("a new connection was opened: ${connections.get()}", connections.get() >= 2)
        assertTrue("no error card: $err", err == null)
        log("R46_Q3_RESULT PASS")
    }

    private companion object { const val BRIDGE = "yu-r46-stall" }
}
