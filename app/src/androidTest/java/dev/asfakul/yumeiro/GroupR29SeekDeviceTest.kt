/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModelProvider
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
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer

/**
 * R29 item 2 on a real device: videos that refused skipping.
 *
 * The clip (`seek_frag60.mp4`) is a real 60 s H.264 + AAC fragmented MP4 without any seek index, the layout an fMP4
 * HLS or one-track DASH download used to be saved as; `seek_plain60.mp4` is the same media as a normal MP4.
 * Every jump goes through the player's own controls (seek bar or double-tap), as a person does it.
 *
 *  a) the fragmented file on the device: the jump lands (the app gives the file an index once), and the file is now
 *     a normal MP4;
 *  b) an fMP4 HLS stream (EXT-X-MAP) downloaded through the real download queue is saved seekable and jumps at once;
 *  c) a server whose stream can't skip (length unknown, so a double-tap skip), with a second server that can: the
 *     jump moves to that server at the chosen time instead of being dropped.
 */
@RunWith(AndroidJUnit4::class)
class GroupR29SeekDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private lateinit var frag: ByteArray
    private lateinit var plain: ByteArray
    private lateinit var init: ByteArray
    private lateinit var segments: List<ByteArray>
    private fun log(s: String) = Log.i(TAG, s)

    private class TwoServers(base: String) : MainAPI() {
        override var name = "YuSeek Movie"
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse =
            newMovieLoadResponse("Seek test clip", url, TvType.Movie, "$mainUrl/v/")
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            // The first (best) server can't seek; the second one can.
            callback(newExtractorLink("Fragmented", "Fragmented", data + "frag.mp4") { quality = Qualities.P1080.value })
            callback(newExtractorLink("Plain", "Plain", data + "plain.mp4") { quality = Qualities.P480.value })
            return true
        }
    }

    /** Top-level MP4 boxes as (type, bytes). */
    private fun boxes(b: ByteArray): List<Pair<String, ByteArray>> {
        val out = ArrayList<Pair<String, ByteArray>>()
        var p = 0
        while (p + 8 <= b.size) {
            // 1 = 64-bit size after the type (the platform muxer writes mdat that way), 0 = to the end of the file.
            var size = ByteBuffer.wrap(b, p, 4).int.toLong() and 0xffffffffL
            val type = String(b, p + 4, 4, Charsets.US_ASCII)
            if (size == 1L && p + 16 <= b.size) size = ByteBuffer.wrap(b, p + 8, 8).long
            else if (size == 0L) size = (b.size - p).toLong()
            require(size >= 8 && p + size <= b.size) { "bad box $type at $p (size $size of ${b.size})" }
            val end = (p + size).toInt()
            out += type to b.copyOfRange(p, end)
            p = end
        }
        return out
    }

    /** True when the file is fragments without an index: the layout that can't be skipped in. */
    private fun unindexedFragments(f: File): Boolean {
        val types = boxes(f.readBytes()).map { it.first }
        val firstMoof = types.indexOf("moof")
        return firstMoof >= 0 && "sidx" !in types.subList(0, firstMoof)
    }

    private fun ranged(request: RecordedRequest, body: ByteArray): MockResponse {
        val range = request.headers["Range"]?.removePrefix("bytes=")?.split("-")
        val from = range?.getOrNull(0)?.toLongOrNull() ?: 0L
        val to = range?.getOrNull(1)?.toLongOrNull()?.coerceAtMost(body.size - 1L) ?: (body.size - 1L)
        val b = MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
        return if (range == null) b.code(200).body(Buffer().write(body)).build()
        else b.code(206).addHeader("Content-Range", "bytes $from-$to/${body.size}")
            .body(Buffer().write(body, from.toInt(), (to - from + 1).toInt())).build()
    }

    @Before fun setUp() {
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        frag = inst.context.assets.open("seek_frag60.mp4").use { it.readBytes() }
        plain = inst.context.assets.open("seek_plain60.mp4").use { it.readBytes() }
        // HLS fMP4 from the same clip: init = ftyp + moov, one segment per moof + mdat pair.
        val all = boxes(frag)
        init = all.takeWhile { it.first != "moof" }.fold(ByteArray(0)) { a, b -> a + b.second }
        val segs = ArrayList<ByteArray>()
        var cur: ByteArray? = null
        for ((type, bytes) in all.dropWhile { it.first != "moof" }) {
            when (type) {
                "moof" -> { cur?.let(segs::add); cur = bytes }
                else -> cur = (cur ?: ByteArray(0)) + bytes
            }
        }
        cur?.let(segs::add)
        segments = segs
        val segSec = 60.0 / segs.size
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path == "/v/frag.mp4" -> ranged(request, frag)
                    path == "/v/plain.mp4" -> ranged(request, plain)
                    path == "/hls/v.m3u8" -> MockResponse.Builder().addHeader("Content-Type", "application/vnd.apple.mpegurl").body(
                        buildString {
                            append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:1\n#EXT-X-PLAYLIST-TYPE:VOD\n")
                            append("#EXT-X-MAP:URI=\"init.mp4\"\n")
                            for (i in segs.indices) append("#EXTINF:%.3f,\ns$i.m4s\n".format(java.util.Locale.ROOT, segSec))
                            append("#EXT-X-ENDLIST\n")
                        },
                    ).build()
                    path == "/hls/init.mp4" -> MockResponse.Builder().addHeader("Content-Type", "video/mp4").body(Buffer().write(init)).build()
                    path.startsWith("/hls/s") && path.endsWith(".m4s") -> {
                        val i = path.removePrefix("/hls/s").removeSuffix(".m4s").toIntOrNull()
                        if (i == null || i !in segs.indices) MockResponse.Builder().code(404).build()
                        else MockResponse.Builder().addHeader("Content-Type", "video/iso.segment").body(Buffer().write(segs[i])).build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        PlaybackDiagnostics.reset("")
        log("setup frag=${frag.size} plain=${plain.size} init=${init.size} segments=${segs.size}")
    }

    @After fun tearDown() {
        rule.runOnUiThread {
            runCatching { OnlineSession.end() }
            runCatching { vm().closeVideoPlayer() }
        }
        SourceHub.remove(BRIDGE)
        runCatching { server.close() }
    }

    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun position(): Long { var p = -1L; inst.runOnMainSync { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }
    private fun seekable(): Boolean { var s = false; inst.runOnMainSync { s = PlaybackSession.playerForTest?.isCurrentMediaItemSeekable == true }; return s }

    private fun shot(name: String) {
        inst.waitForIdleSync()
        val bmp = inst.uiAutomation.takeScreenshot() ?: return
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "r29seek_$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun controlsUp() {
        if (has("video_seekbar")) return
        rule.onNodeWithTag("video_player_root", true).performClick()
        rule.waitUntil(10_000) { has("video_seekbar") }
    }

    /** Drags the player's own seek bar to [fraction] of the video, as a person does. */
    private fun dragSeekBar(fraction: Float) {
        controlsUp()
        rule.waitForIdle()
        rule.onAllNodesWithTag("video_seekbar", true)[0].performSemanticsAction(SemanticsActions.SetProgress) { it(fraction) }
        rule.waitForIdle()
    }

    private fun waitPlaying(what: String) {
        rule.waitUntil(120_000) { PlaybackDiagnostics.state.value.firstFrame || OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED }
        assertTrue("$what did not play: ${OnlineSession.state.value?.message} ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
        rule.waitUntil(10_000) { has("video_player_root") }
        Thread.sleep(1500) // a moment of playback, as a person watches before skipping
    }

    /** Double-taps the right side of the video (skip forward), the gesture for a stream whose length is unknown. */
    private fun doubleTapRight() {
        rule.onNodeWithTag("video_player_root", true).performTouchInput { doubleClick(Offset(width * 0.85f, height * 0.5f)) }
        rule.waitForIdle()
    }

    /** Waits up to [ms] for the position to reach [atLeast]; returns the last position seen. */
    private fun waitPosition(atLeast: Long, ms: Long): Long {
        val until = System.currentTimeMillis() + ms
        var p = position()
        while (System.currentTimeMillis() < until) {
            p = position()
            if (p >= atLeast) return p
            Thread.sleep(250)
        }
        return p
    }

    private fun playFile(f: File, id: String) {
        val item = VideoItem(id = id, title = "Seek test ${f.name}", durationMs = 60_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
        rule.runOnUiThread { vm().playVideo(item) }
        waitPlaying(id)
    }

    @Test fun a_fragmentedFileOnTheDeviceSkips() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(null), "r29seek").apply { mkdirs() }
        val f = File(dir, "frag_${System.currentTimeMillis()}.mp4").apply { writeBytes(frag) }
        assertTrue("test clip must start without a seek index", unindexedFragments(f))
        playFile(f, "r29-seek-a")
        log("A opened seekable=${seekable()} pos=${position()}")
        shot("a_open")
        dragSeekBar(0.5f) // 30 s
        val p = waitPosition(27_000L, 60_000L)
        shot("a_after")
        val indexed = !unindexedFragments(f)
        val line = "A pos=$p seekable=${seekable()} fileIndexed=$indexed size=${f.length()}"
        log(line)
        assertTrue("A: jump to 30 s did not land: $line", p >= 27_000L)
        assertTrue("A: player still can't seek: $line", seekable())
        assertTrue("A: the file still has no seek index: $line", indexed)
        // A second jump, back to 10 s, lands at once now.
        dragSeekBar(10f / 60f)
        Thread.sleep(1500)
        val back = position()
        log("A back=$back")
        assertTrue("A: second jump to 10 s did not land: $back", back in 8_000L..20_000L)
        log("A_RESULT PASS")
        f.delete()
    }

    @Test fun b_fmp4HlsDownloadIsSavedSeekable() = runBlocking<Unit> {
        FirstRun.toTabs(rule)
        OnlineDownloads.ensureLoaded(ctx)
        val title = "YuSeek HLS ${System.currentTimeMillis()}"
        val link = OnlineLink("Test", "test", "$base/hls/v.m3u8", null, 720, true, false, emptyMap())
        assertEquals(null, OnlineDownloads.enqueue(ctx, title, "yu-test", "t-seek-$title", "E1", null, emptyMap(), link))
        val id = OnlineDownloads.items.value.first { it.title == title }.id
        val until = System.currentTimeMillis() + 120_000L
        var item = OnlineDownloads.get(id)
        while (System.currentTimeMillis() < until) {
            item = OnlineDownloads.get(id)
            if (item != null && (item.status == OnlineDownloads.Status.DONE || item.status == OnlineDownloads.Status.FAILED)) break
            delay(250)
        }
        val done = requireNotNull(item) { "download vanished" }
        val file = OnlineDownloads.fileOf(ctx, done)
        val line = "B status=${done.status} error=${done.error} file=${file.name} size=${file.length()} fragments=${file.isFile && unindexedFragments(file)}"
        log(line)
        assertEquals(line, OnlineDownloads.Status.DONE, done.status)
        assertFalse("B: download saved without a seek index: $line", unindexedFragments(file))
        // Plays offline and jumps at once (no fixing step needed).
        playFile(file, "r29-seek-b")
        assertTrue("B: saved file is not seekable", seekable())
        dragSeekBar(40f / 60f)
        val p = waitPosition(37_000L, 10_000L)
        shot("b_after")
        log("B pos=$p")
        assertTrue("B: jump to 40 s did not land: $p", p >= 37_000L)
        log("B_RESULT PASS")
        rule.runOnUiThread { vm().closeVideoPlayer() }
        OnlineDownloads.delete(ctx, id)
    }

    @Test fun c_serverThatCantSkipMovesToOneThatCan() {
        val api = TwoServers(base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
        val detail = runBlocking { OnlineRepository.load(api, "$base/title/seek") }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, episodeIndex = 0) }
        waitPlaying("c")
        val first = OnlineSession.state.value?.link?.url.orEmpty()
        log("C opened link=$first seekable=${seekable()}")
        assertTrue("C: the unskippable server must play first (got $first)", first.endsWith("/v/frag.mp4"))
        assertFalse("C: the fragmented stream should not be seekable", seekable())
        shot("c_open")
        val from = position()
        doubleTapRight() // +10 s
        val p = waitPosition(from + 8_000L, 60_000L)
        val now = OnlineSession.state.value?.link?.url.orEmpty()
        shot("c_after")
        val line = "C pos=$p link=$now seekable=${seekable()}"
        log(line)
        assertTrue("C: did not move to the server that can skip: $line", now.endsWith("/v/plain.mp4"))
        assertTrue("C: the +10 s jump from $from did not land: $line", p >= from + 8_000L)
        log("C_RESULT PASS")
    }

    private companion object {
        const val TAG = "GR29_SEEK"
        const val BRIDGE = "yu-seek-test"
    }
}
