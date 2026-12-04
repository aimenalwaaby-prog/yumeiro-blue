/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.telegram.td.TdClient
import dev.asfakul.yumeiro.online.telegram.td.TdFileSource
import dev.asfakul.yumeiro.online.telegram.td.TdHub
import dev.asfakul.yumeiro.online.telegram.td.TdJson
import dev.asfakul.yumeiro.online.telegram.td.TdTransport
import dev.asfakul.yumeiro.online.telegram.td.int
import dev.asfakul.yumeiro.online.telegram.td.long
import dev.asfakul.yumeiro.online.telegram.td.type
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.local.LocalStreamServer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * R28 item 5: a signed-in Telegram video in Yumeiro's own player. The phone has no Telegram account in CI, so the
 * TDLib side is a stand-in that behaves like TDLib's file downloader (one download position per file, moved by every
 * `downloadFile`, parts kept on disk, `updateFile` after each part, a few MB/s); everything after it is the real
 * app: [TdFileSource], the loopback [LocalStreamServer] and the default player, playing a real MP4 whose index sits
 * at the end of the file (how most Telegram uploads are muxed). Before the fix the player sat on "Reading video
 * details…".
 */
@RunWith(AndroidJUnit4::class)
class GroupR28TelegramPlayDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR28Tg", s)
    private var td: TdLikeFiles? = null

    private fun position(): Long { var p = -1L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }

    @After fun tearDown() { td?.stop(); rule.runOnUiThread { PlaybackSession.releaseNow() } }

    @Test fun a_signedInTelegramVideoPlaysInTheDefaultPlayer() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        FirstRun.toTabs(rule)
        rule.waitUntil(30_000) { FirstRun.hasNav(rule, "nav_tab_yumix") }
        val bytes = inst.context.assets.open("telegram/tg_moov_end.mp4").use { it.readBytes() }
        val fake = TdLikeFiles(bytes, File(ctx.cacheDir, "tg-r28-${System.nanoTime()}.mp4"), bytesPerSecond = 3L * 1024 * 1024).also { td = it }
        val client = TdHub(fake, pollSeconds = 0.2).newClient()
        val src = TdFileSource(client, TdLikeFiles.FILE_ID, bytes.size.toLong(), "video/mp4")
        val url = LocalStreamServer.shared.publish(src)
        PlaybackDiagnostics.reset("")
        val t0 = SystemClock.elapsedRealtime()
        rule.runOnUiThread {
            dev.asfakul.yumeiro.stream.IncomingMedia.open(ctx, StreamRequest(url = url, title = "Solo Leveling · Telegram", format = StreamFormat.PROGRESSIVE))
        }
        val played = runCatching { rule.waitUntil(45_000) { PlaybackDiagnostics.state.value.firstFrame }; true }.getOrDefault(false)
        val ms = SystemClock.elapsedRealtime() - t0
        FirstRun.shot("gr28tg_player")
        log("GR28_TG played=$played firstFrameMs=$ms requests=${fake.requests.get()} moves=${fake.moves.get()} error=${PlaybackDiagnostics.state.value.error}")
        assertTrue("Telegram video never reached its first frame (moves=${fake.moves.get()}, requests=${fake.requests.get()}) · ${FirstRun.onScreen(rule).take(300)}", played)
        // It keeps playing: the position moves on for a few seconds.
        val p0 = position()
        SystemClock.sleep(4_000)
        val p1 = position()
        log("GR28_TG position $p0 -> $p1")
        assertTrue("playback did not move on: $p0 -> $p1", p1 > p0)
        LocalStreamServer.shared.unpublish(url); src.close()
        log("GR28_TG_RESULT PASS")
    }
}

/**
 * The part of TDLib a Telegram video needs: `downloadFile` (offset, limit 0) moves the file's one download position,
 * downloaded parts stay on disk, every finished part sends `updateFile`, `cancelDownloadFile` stops. Answers carry
 * the file object, as TDLib's do.
 */
internal class TdLikeFiles(private val data: ByteArray, private val target: File, private val bytesPerSecond: Long) : TdTransport {
    companion object { const val FILE_ID = 77; const val PART = 128 * 1024 }
    private val queue = LinkedBlockingQueue<String>()
    private val have = BooleanArray((data.size + PART - 1) / PART)
    private val lock = Object()
    @Volatile private var cursor = -1
    @Volatile private var offset = 0L
    @Volatile private var running = true
    private var clientId = 0
    val requests = AtomicInteger()
    val moves = AtomicInteger()
    /** R28 item 50: downloadFile asked for a place whose bytes were already on disk (wasted cursor move). */
    val refetch = AtomicInteger()
    /** R28 item 50: the file reference expired; downloadFile fails as TDLib's does until the post is read again. */
    @Volatile var expired = false
    private val raf = RandomAccessFile(target, "rw").apply { setLength(data.size.toLong()) }
    private val worker = Thread({ loop() }, "td-like").apply { isDaemon = true; start() }

    // The worker may be mid-part: close the file under the same lock its write takes, and it checks [running] first.
    fun stop() { running = false; synchronized(lock) { lock.notifyAll(); runCatching { raf.close() } }; target.delete() }

    private fun loop() {
        val partMs = (PART * 1000L / bytesPerSecond).coerceAtLeast(1)
        while (running) {
            val part = synchronized(lock) {
                var c = cursor
                while (running && (c < 0 || have.all { it })) { lock.wait(500); c = cursor }
                if (!running) return
                // From the download position on, the next part not on disk yet.
                var p = c
                while (p < have.size && have[p]) p++
                if (p >= have.size) { p = have.indexOfFirst { !it } }
                p
            }
            if (part < 0) continue
            SystemClock.sleep(partMs)
            val start = part.toLong() * PART
            val len = minOf(PART.toLong(), data.size - start).toInt()
            synchronized(lock) {
                if (!running) return
                raf.seek(start); raf.write(data, start.toInt(), len)
                have[part] = true
                if (have.all { it }) cursor = -1
            }
            queue.put(update().toString())
        }
    }

    private fun prefixFrom(off: Long): Long {
        var p = (off / PART).toInt()
        var n = 0L
        while (p < have.size && have[p]) { n += minOf(PART.toLong(), data.size - p.toLong() * PART); p++ }
        return (n - (off - (off / PART) * PART)).coerceAtLeast(0)
    }

    fun fileObject(): JsonObject = synchronized(lock) {
        val done = have.all { it }
        buildJsonObject {
            put("@type", "file"); put("id", FILE_ID); put("size", data.size.toLong()); put("expected_size", data.size.toLong())
            put("local", buildJsonObject {
                put("@type", "localFile"); put("path", target.absolutePath)
                put("is_downloading_active", !done && cursor >= 0); put("is_downloading_completed", done)
                put("download_offset", offset); put("downloaded_prefix_size", prefixFrom(offset))
                put("downloaded_size", have.count { it }.toLong() * PART)
            })
        }
    }

    private fun update() = JsonObject(mapOf("@type" to JsonPrimitive("updateFile"), "file" to fileObject(), "@client_id" to JsonPrimitive(clientId)))

    override fun createClientId(): Int = 1.also { clientId = it }
    override fun send(clientId: Int, request: String) {
        val o = TdJson.parseToJsonElement(request).jsonObject
        val extra = o["@extra"]
        when (o.type()) {
            "downloadFile" -> {
                requests.incrementAndGet()
                if (expired) {
                    queue.put(buildJsonObject { put("@type", "error"); put("code", 400); put("message", "FILE_REFERENCE_EXPIRED"); extra?.let { put("@extra", it) }; put("@client_id", clientId) }.toString())
                    return
                }
                val off = o.long("offset").coerceIn(0, data.size.toLong() - 1)
                synchronized(lock) { if (have[(off / PART).toInt()]) refetch.incrementAndGet() }
                synchronized(lock) {
                    if (off != offset || cursor < 0) { if (off != offset) moves.incrementAndGet(); offset = off; cursor = (off / PART).toInt() }
                    lock.notifyAll()
                }
                val answer = JsonObject(fileObject() + mapOf("@client_id" to JsonPrimitive(clientId)) + (extra?.let { mapOf("@extra" to it) } ?: emptyMap()))
                queue.put(answer.toString())
            }
            "cancelDownloadFile" -> synchronized(lock) { cursor = -1; lock.notifyAll() }
            // TDLib: how many bytes are on disk from an offset on, wherever the download position is.
            "getFileDownloadedPrefixSize" -> {
                val n = synchronized(lock) { prefixFrom(o.long("offset").coerceIn(0, data.size.toLong())) }
                queue.put(buildJsonObject { put("@type", "fileDownloadedPrefixSize"); put("size", n); extra?.let { put("@extra", it) }; put("@client_id", clientId) }.toString())
            }
            else -> if (extra != null) queue.put(buildJsonObject { put("@type", "ok"); put("@extra", extra); put("@client_id", clientId) }.toString())
        }
    }
    override fun receive(timeoutSeconds: Double): String? = queue.poll((timeoutSeconds * 1000).toLong(), TimeUnit.MILLISECONDS)
    override fun execute(request: String): String? = null
}
