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
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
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
 * r41 item 58 on a real emulator: a website's video plays, then the site stops sending bytes mid-file (the
 * connection stays open, nothing more arrives). Before, a single link had no watch after its first frame, so the
 * picture sat on one frame forever. Now the player reopens by itself (other headers) and plays on to the end, with
 * no error card and nobody touching the screen.
 *
 * A tiny local HTTP server: the first connection sends the headers for the whole file and 40 % of the bytes, then
 * goes silent; later connections answer Range requests normally. Log tag YuR41Stall; R41_58_RESULT PASS is the evidence.
 */
@RunWith(AndroidJUnit4::class)
class GroupR41StallDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR41Stall", s)

    private lateinit var clip: ByteArray
    private lateinit var server: ServerSocket
    private val connections = AtomicInteger(0)
    @Volatile private var running = true

    @Before fun setUp() {
        clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = ServerSocket(0)
        thread(isDaemon = true, name = "r41-stall-server") {
            while (running) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                val n = connections.incrementAndGet()
                thread(isDaemon = true) { serve(s, first = n == 1) }
            }
        }
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        running = false
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { server.close() }
    }

    private fun serve(s: Socket, first: Boolean) = runCatching {
        s.use {
            val reader = s.getInputStream().bufferedReader()
            val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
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
            if (first && from == 0) {
                // 40 % of the file (about 4.8 s of the 12 s clip), then silence with the socket left open.
                out.write(clip, 0, clip.size * 2 / 5); out.flush()
                log("connection 1: sent ${clip.size * 2 / 5} of ${clip.size} bytes, now silent")
                while (running && !s.isClosed) Thread.sleep(500)
            } else {
                out.write(clip, from, clip.size - from); out.flush()
                log("connection ${connections.get()}: range $from → ${clip.size - from} bytes")
            }
        }
    }

    private fun position(): Long { var p = -1L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }
    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            Thread.sleep(1_000)
            runCatching { rule.mainClock.advanceTimeBy(1_000) }
        }
        if (!ok) FirstRun.shot("r41_stall_${what.replace(' ', '_')}")
        assertTrue("$what (after $ms ms) · pos=${position()} connections=${connections.get()} playback=${PlaybackDiagnostics.state.value} · ${steps()} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun steps(): String = FirstRun.shell("logcat -d -s VideoPlayer:*").lines().filter { "r41-58" in it || "R28-05" in it || "r39-44" in it }.takeLast(6).joinToString(" | ")

    @Test fun a_websiteVideoThatStopsMidFileRecoversByItself() {
        FirstRun.shell("logcat -c")
        val base = "http://127.0.0.1:${server.localPort}"
        rule.runOnUiThread {
            IncomingMedia.open(ctx, StreamRequest(url = "$base/media/stall.mp4", title = "R41 stall", referer = "$base/watch/stall.html", pageUrl = "$base/watch/stall.html"))
        }
        wait("first frame", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
        // The clip stops arriving at about 4.8 s; it must play past 7 s by itself.
        wait("played on past the stall by itself", 70_000) { position() >= 7_000L }
        val err = PlaybackDiagnostics.state.value.error
        val s = steps()
        log("pos=${position()} connections=${connections.get()} error=$err steps=$s")
        assertTrue("the r41-58 stall step ran: $s", "r41-58" in s)
        assertTrue("a new connection was opened: ${connections.get()}", connections.get() >= 2)
        assertTrue("no error card: $err", err == null)
        log("R41_58_RESULT PASS")
    }
}
