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
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import dev.asfakul.yumeiro.online.telegram.td.long
import dev.asfakul.yumeiro.online.telegram.td.type
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.local.LocalStreamServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * R28 item 50 (owner, 2026-11-30): "Yumeiro's Telegram can't play every video, Hikari can." Audit:
 * AUDIT_R28_TELEGRAM_VS_HIKARI.md (docs repo). No Telegram account exists in CI, so TDLib is the stand-in
 * [TdLikeFiles] (one download position per file, parts kept on disk, updateFile per part) plus a scripted chat for the
 * message lookups; the app side ([TdFileSource], [LocalStreamServer], the default player, [TgLibrary]) is the real code.
 *
 * Checks (log tag YuR28TgHikari, lines `GR28_TGH <check> PASS|FAIL`):
 *  - cached_no_refetch: a moov-at-end video reaches its first frame without asking TDLib again for bytes it already
 *    has on disk (before: reading the start again after the moov sent downloadFile back to offset 0).
 *  - stale_reference: the file reference expired; the source reads the post again once and plays.
 *  - album_tail: a link to an album's caption (text) finds the video in the next messages.
 *  - page_100: chat and search pages ask TDLib for 100 messages.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28TelegramHikariDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR28TgHikari", s)
    private val fails = mutableListOf<String>()
    private var td: TdLikeFiles? = null

    private fun check(name: String, ok: Boolean, detail: String) {
        log("GR28_TGH $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) fails += "$name: $detail"
    }

    @After fun tearDown() { td?.stop(); rule.runOnUiThread { PlaybackSession.releaseNow() } }

    private fun play(url: String): Pair<Boolean, Long> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PlaybackDiagnostics.reset("")
        val t0 = SystemClock.elapsedRealtime()
        rule.runOnUiThread {
            dev.asfakul.yumeiro.stream.IncomingMedia.open(ctx, StreamRequest(url = url, title = "Telegram · R28 50", format = StreamFormat.PROGRESSIVE))
        }
        val played = runCatching { rule.waitUntil(45_000) { PlaybackDiagnostics.state.value.firstFrame }; true }.getOrDefault(false)
        return played to (SystemClock.elapsedRealtime() - t0)
    }

    /** The source with a "read the post again" hook when this build has one (the old build has no such parameter). */
    private fun source(client: TdClient, size: Long, fresh: suspend () -> JsonObject?): TdFileSource {
        val withRefresh = TdFileSource::class.java.constructors.firstOrNull { it.parameterCount == 7 && it.parameterTypes[6] == Function1::class.java }
        return if (withRefresh != null) {
            withRefresh.newInstance(client, TdLikeFiles.FILE_ID, size, "video/mp4", 25_000L, 4L * 1024 * 1024, fresh) as TdFileSource
        } else TdFileSource(client, TdLikeFiles.FILE_ID, size, "video/mp4")
    }

    @Test fun a_telegramPlaysWhatHikariPlays() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        FirstRun.toTabs(rule)
        rule.waitUntil(30_000) { FirstRun.hasNav(rule, "nav_tab_yumix") }
        val bytes = inst.context.assets.open("telegram/tg_moov_end.mp4").use { it.readBytes() }

        // cached_no_refetch
        run {
            val fake = TdLikeFiles(bytes, File(ctx.cacheDir, "tgh-a-${System.nanoTime()}.mp4"), bytesPerSecond = 1L * 1024 * 1024).also { td = it }
            val client = TdHub(fake, pollSeconds = 0.2).newClient()
            val src = source(client, bytes.size.toLong()) { null }
            val url = LocalStreamServer.shared.publish(src)
            val (played, ms) = play(url)
            FirstRun.shot("gr28tgh_cached")
            check("cached_no_refetch", played && fake.refetch.get() == 0,
                "played=$played firstFrameMs=$ms refetch=${fake.refetch.get()} moves=${fake.moves.get()} requests=${fake.requests.get()}")
            rule.runOnUiThread { PlaybackSession.releaseNow() }
            LocalStreamServer.shared.unpublish(url); src.close(); fake.stop(); td = null
        }

        // stale_reference
        run {
            val fake = TdLikeFiles(bytes, File(ctx.cacheDir, "tgh-b-${System.nanoTime()}.mp4"), bytesPerSecond = 3L * 1024 * 1024).also { td = it }
            fake.expired = true
            val client = TdHub(fake, pollSeconds = 0.2).newClient()
            var reread = 0
            val src = source(client, bytes.size.toLong()) { reread++; fake.expired = false; fake.fileObject() }
            val url = LocalStreamServer.shared.publish(src)
            val (played, ms) = play(url)
            FirstRun.shot("gr28tgh_stale")
            check("stale_reference", played && reread == 1, "played=$played firstFrameMs=$ms reread=$reread error=${PlaybackDiagnostics.state.value.error}")
            rule.runOnUiThread { PlaybackSession.releaseNow() }
            LocalStreamServer.shared.unpublish(url); src.close(); fake.stop(); td = null
        }

        // album_tail + page_100
        run {
            val chat = ScriptedChat()
            val client = TdHub(chat, pollSeconds = 0.05).newClient()
            val lib = TgLibrary(client)
            val v = runCatching { runBlocking { lib.postVideo("yumeiro_test", 500) } }.getOrNull()
            check("album_tail", v != null && v.messageId == ScriptedChat.VIDEO_ID && v.fileId == 901,
                "video=${v?.messageId}/${v?.fileId} asked=${chat.types()}")
            runCatching { runBlocking { lib.videos(ScriptedChat.CHAT) } }
            runCatching { runBlocking { lib.videos(ScriptedChat.CHAT, query = "episode") } }
            val limits = chat.sent.filter { it.type() == "getChatHistory" && it.long("from_message_id") == 0L || it.type() == "searchChatMessages" }.map { it.long("limit") }
            check("page_100", limits.size == 2 && limits.all { it == 100L }, "limits=$limits")
        }

        log("GR28_TGH_RESULT ${if (fails.isEmpty()) "PASS" else "FAIL"}")
        assertTrue("item 50 checks failed: $fails", fails.isEmpty())
    }
}

/**
 * A channel as TDLib describes it: post 500 is an album caption (text only), 501 a photo, 502 the video file (same
 * album), 503 another video. getChatHistory answers newest first, as TDLib does.
 */
internal class ScriptedChat : TdTransport {
    companion object { const val CHAT = -1001000000777L; const val VIDEO_ID = 502L * 1048576 }
    private val queue = LinkedBlockingQueue<String>()
    val sent = CopyOnWriteArrayList<JsonObject>()
    fun types(): List<String> = sent.map { it.type() }

    private fun msg(id: Long, album: Long, content: JsonElement) = buildJsonObject {
        put("@type", "message"); put("id", id); put("chat_id", CHAT); put("date", 1_764_000_000); put("media_album_id", album); put("content", content)
    }
    private fun text(t: String) = buildJsonObject { put("@type", "messageText"); put("text", buildJsonObject { put("@type", "formattedText"); put("text", t) }) }
    private fun file(id: Int, size: Long) = buildJsonObject {
        put("@type", "file"); put("id", id); put("size", size); put("expected_size", size)
        put("local", buildJsonObject { put("@type", "localFile"); put("path", ""); put("download_offset", 0); put("downloaded_prefix_size", 0) })
    }
    private fun video(fid: Int, name: String) = buildJsonObject {
        put("@type", "messageVideo")
        put("video", buildJsonObject {
            put("@type", "video"); put("duration", 1420); put("width", 1280); put("height", 720); put("file_name", name); put("mime_type", "video/mp4")
            put("video", file(fid, 300_000_000))
        })
        put("caption", buildJsonObject { put("@type", "formattedText"); put("text", "") })
    }
    private fun photo() = buildJsonObject { put("@type", "messagePhoto"); put("caption", buildJsonObject { put("@type", "formattedText"); put("text", "") }) }

    private val caption = msg(500L * 1048576, 77, text("Episode 5 — 720p"))
    private val history = listOf(
        msg(503L * 1048576, 0, video(902, "other.mp4")),
        msg(VIDEO_ID, 77, video(901, "ep05.mp4")),
        msg(501L * 1048576, 77, photo()),
        caption,
    )

    override fun createClientId(): Int = 1
    override fun send(clientId: Int, request: String) {
        val o = TdJson.parseToJsonElement(request).jsonObject
        sent += o
        val extra = o["@extra"] ?: return
        val answer: JsonObject = when (o.type()) {
            "getMessageLinkInfo" -> buildJsonObject { put("@type", "messageLinkInfo"); put("chat_id", CHAT); put("message", caption) }
            "getChatHistory" -> buildJsonObject {
                put("@type", "messages"); put("total_count", history.size)
                put("messages", buildJsonArray { history.forEach { add(it) } })
            }
            "searchChatMessages" -> buildJsonObject {
                put("@type", "foundChatMessages"); put("total_count", 1); put("next_from_message_id", 0)
                put("messages", buildJsonArray { add(history[1]) })
            }
            else -> buildJsonObject { put("@type", "ok") }
        }
        queue.put(JsonObject(answer + mapOf("@extra" to extra, "@client_id" to JsonPrimitive(clientId))).toString())
    }
    override fun receive(timeoutSeconds: Double): String? = queue.poll((timeoutSeconds * 1000).toLong(), TimeUnit.MILLISECONDS)
    override fun execute(request: String): String? = null
}
