/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.intel.ai.AiPreset
import dev.asfakul.yumeiro.intel.ai.AiSettings
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamResolver
import dev.asfakul.yumeiro.stream.StreamSubtitle
import dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R28 item 6: subtitle discovery and AI translation for videos that are not online-extension episodes, here a
 * Telegram post, in the real player:
 *
 * - a: the post came with an English subtitle. Captions → Translate subtitles → Bengali → Translate: the translated
 *   track goes into this player, is selected, and the video keeps playing.
 * - b: the post has no subtitle. The same finder the online episodes use (SubDL here, a local server standing in)
 *   is asked for the post's name with the episode read from it ("Solo Leveling", season 1, episode 3); its English
 *   file is downloaded, translated and turned on.
 *
 * The video, the subtitle site and the AI server are a local MockWebServer. Log tag YuR28OSub;
 * GR28_OSUB_RESULT_A / _B PASS are the evidence.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28OtherSubsDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("YuR28OSub", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val tag = System.nanoTime().toString().takeLast(6)
    private val searches = CopyOnWriteArrayList<String>()
    private var zips = 0

    private val srt = buildString {
        for (i in 0 until 400) {
            val a = i * 3_000L; val b = a + 2_500L
            append(i + 1).append('\n').append(t(a)).append(" --> ").append(t(b)).append('\n').append("Line number ${i + 1}.").append("\n\n")
        }
    }
    private fun t(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

    private fun zip(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("Solo.Leveling.S01E03.1080p.WEB.en.srt")); z.write(srt.toByteArray()); z.closeEntry()
        }
        return out.toByteArray()
    }

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_skip_2950.mp4").use { it.readBytes() }
        val zipBytes = zip()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                return when {
                    p == "/v.mp4" -> {
                        val range = request.headers["Range"]
                        val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toLongOrNull() ?: 0L
                        if (start >= clip.size) return MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${clip.size}").build()
                        val end = (range?.substringAfter('-', "")?.toLongOrNull() ?: (clip.size - 1L)).coerceAtMost(clip.size - 1L)
                        MockResponse.Builder().code(if (range != null) 206 else 200)
                            .addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                            .apply { if (range != null) addHeader("Content-Range", "bytes $start-$end/${clip.size}") }
                            .throttleBody(65_536L, 250L, TimeUnit.MILLISECONDS)
                            .body(Buffer().write(clip, start.toInt(), (end - start + 1).toInt())).build()
                    }
                    p == "/sub/en.srt" -> MockResponse.Builder().code(200).addHeader("Content-Type", "application/x-subrip").body(srt).build()
                    // SubDL's API (search) and its download host.
                    p == "/subdl/subtitles" -> {
                        searches += request.url.toString()
                        json(JSONObject().put("status", true).put("subtitles", JSONArray().put(JSONObject()
                            .put("url", "/subtitle/r28-$tag.zip").put("release_name", "Solo.Leveling.S01E03.1080p.WEB").put("language", "EN"))))
                    }
                    p == "/subtitle/r28-$tag.zip" -> { zips++; MockResponse.Builder().code(200).addHeader("Content-Type", "application/zip").body(Buffer().write(zipBytes)).build() }
                    p == "/v1/models" -> json(JSONObject().put("data", JSONArray().put(JSONObject().put("id", "yu-local").put("context_length", 8192))))
                    p == "/v1/chat/completions" -> json(chatReply(JSONObject(request.body?.utf8().orEmpty())))
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        Profiles.init(ctx)
        AiSettings.clear(ctx)
        AiSettings.setProvider(ctx, AiPreset.CUSTOM)
        AiSettings.setExtra(ctx, "$base/v1")
        AiSettings.setModel(ctx, "yu-local")
        rule.runOnUiThread { PlaybackSession.releaseNow(); OnlineSession.setStateForTest(null) }
        SubtitleTranslate.cancel()
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { SubtitleTranslate.cancel() }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { AiSettings.clear(ctx) }
        runCatching { dev.asfakul.yumeiro.online.subtitles.SubDL.unlink(ctx) }
        dev.asfakul.yumeiro.online.subtitles.SubDL.baseForTest = null
        dev.asfakul.yumeiro.online.subtitles.SubtitleHub.keylessForTest = null
        setDl(null)
        runCatching { server.close() }
    }

    /** Reflection: the download-host hook is new with item 6, and this test also runs on the code before it. */
    private fun setDl(v: String?) = runCatching {
        dev.asfakul.yumeiro.online.subtitles.SubDL::class.java.getDeclaredField("dlForTest").apply { isAccessible = true }.set(null, v)
    }.isSuccess

    private fun json(o: JSONObject) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(o.toString()).build()

    private fun chatReply(req: JSONObject): JSONObject {
        val msgs = req.optJSONArray("messages") ?: JSONArray()
        val system = (0 until msgs.length()).map { msgs.getJSONObject(it) }.firstOrNull { it.optString("role") == "system" }?.optString("content").orEmpty()
        val user = (0 until msgs.length()).map { msgs.getJSONObject(it) }.lastOrNull { it.optString("role") == "user" }?.optString("content").orEmpty()
        val content = if (system.contains("subtitles", true) && user.startsWith("{")) {
            val lines = JSONObject(user).optJSONArray("lines") ?: JSONArray()
            JSONObject().put("t", JSONArray((0 until lines.length()).map { "[bn] " + lines.optString(it) })).toString()
        } else "ready"
        return JSONObject().put("model", "yu-local").put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("role", "assistant").put("content", content))))
    }

    private fun player(): Player? = PlaybackSession.playerForTest
    private fun selectedText(): String? {
        var label: String? = null
        rule.runOnUiThread {
            val sel = player()?.currentTracks?.groups?.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
            label = sel?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).label } }
        }
        return label
    }
    private fun playing(): Pair<Boolean, Long> {
        var r = false to -1L
        rule.runOnUiThread { val p = player(); r = (p?.playbackState == Player.STATE_READY && p.isPlaying) to (p?.currentPosition ?: -1L) }
        return r
    }

    private fun keepsPlaying(what: String, moveMs: Long = 2_000L, ms: Long = 30_000L) {
        val until = System.currentTimeMillis() + ms
        var start = -1L
        while (System.currentTimeMillis() < until) {
            val (on, pos) = playing()
            if (on) { if (start < 0) start = pos else if (pos - start >= moveMs) { log("GR28_OSUB $what ok at $pos"); return } }
            Thread.sleep(250)
        }
        FirstRun.shot("gr28_osub_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        throw AssertionError("$what: playback did not keep going · ${PlaybackDiagnostics.state.value}")
    }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(t: String) {
        val n = rule.onAllNodesWithTag(t, true).onFirst()
        runCatching { n.performScrollTo() }
        n.performClick(); rule.waitForIdle()
    }

    /** A player control (on the bar, or in the More menu when the bar is full). */
    private fun control(t: String) {
        repeat(5) {
            if (!has(t) && !has("${t}_menu") && !has("video_more_btn")) runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            if (runCatching { rule.waitUntil(3_000) { has(t) || has("video_more_btn") }; true }.getOrDefault(false)) {
                if (has(t)) { rule.onAllNodesWithTag(t, true)[0].performClick(); return }
                if (!has("${t}_menu")) runCatching { rule.onAllNodesWithTag("video_more_btn", true)[0].performClick() }
                if (runCatching { rule.waitUntil(3_000) { has("${t}_menu") }; true }.getOrDefault(false)) { rule.onAllNodesWithTag("${t}_menu", true)[0].performClick(); return }
            }
        }
        FirstRun.shot("gr28_osub_control_missing_$t")
        throw AssertionError("control '$t' never showed · ${FirstRun.onScreen(rule)}")
    }

    private fun playTelegram(title: String, subs: List<StreamSubtitle>) {
        rule.runOnUiThread {
            IncomingMedia.open(ctx, StreamRequest(url = "$base/v.mp4", title = title, format = StreamFormat.PROGRESSIVE, referer = "https://t.me/",
                group = StreamResolver.TELEGRAM_GROUP, subtitles = subs), id = "tg-r28-$tag-${subs.size}")
        }
        val first = runCatching { rule.waitUntil(60_000) { PlaybackDiagnostics.state.value.firstFrame }; true }.getOrDefault(false)
        assertTrue("first frame · ${PlaybackDiagnostics.state.value}", first)
        assertTrue("not an online session", OnlineSession.state.value == null)
        rule.runOnUiThread { player()?.repeatMode = Player.REPEAT_MODE_ONE; player()?.playWhenReady = true }
        keepsPlaying("before translation")
    }

    /** Captions → Translate subtitles → Bengali → Translate, all through the player's own UI. */
    private fun translateFromThePlayer(shot: String): SubtitleTranslate.Status {
        control("video_subtitle_btn")
        rule.waitUntil(10_000) { has("translate_subtitle_btn") }
        FirstRun.shot("${shot}_captions")
        tap("translate_subtitle_btn")
        rule.waitUntil(10_000) { has("player_translate_dialog") && has("subtitle_translate_lang") }
        tap("subtitle_translate_lang")
        // R28 item 51: the language is picked in the searchable world-language picker (it was a dropdown).
        rule.waitUntil(10_000) { has("lang_picker_search") }
        rule.onAllNodesWithTag("lang_picker_search", true)[0].performTextInput("bn") // the code matches whether the name reads Bangla or Bengali
        rule.waitUntil(10_000) { has("lang_pick_bn") }
        tap("lang_pick_bn")
        rule.waitUntil(10_000) { !has("lang_picker") }
        FirstRun.shot("${shot}_card")
        tap("subtitle_translate_start")
        runCatching { rule.waitUntil(150_000) { SubtitleTranslate.status.value.let { it is SubtitleTranslate.Status.Ready || it is SubtitleTranslate.Status.Failed } } }
        FirstRun.shot("${shot}_done")
        val st = SubtitleTranslate.status.value
        if (has("player_translate_close")) tap("player_translate_close")
        return st
    }

    private fun waitTrack(what: String) {
        val ok = runCatching { rule.waitUntil(20_000) { selectedText()?.contains("translated") == true }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("gr28_osub_fail_track")
        assertTrue("$what · selected text track = ${selectedText()}", ok)
    }

    @Test fun a_telegramPostWithEnglishIsTranslatedInThePlayer() {
        playTelegram("🎬 Demon Slayer — Episode 5 [1080p] #anime @r28channel",
            listOf(StreamSubtitle(url = "$base/sub/en.srt", label = "English", language = "en", mimeType = "application/x-subrip")))
        val st = translateFromThePlayer("gr28_osub_a")
        log("GR28_OSUB a: $st")
        assertTrue("translation finished: $st", st is SubtitleTranslate.Status.Ready)
        assertTrue("the post's own English track was the source: $st", (st as SubtitleTranslate.Status.Ready).source.contains("from the source"))
        assertTrue("no subtitle site was asked", searches.isEmpty())
        waitTrack("the Bengali track is on")
        keepsPlaying("after the Bengali track", moveMs = 3_000L)
        FirstRun.shot("gr28_osub_a_playing")
        log("GR28_OSUB_RESULT_A PASS")
    }

    @Test fun b_telegramPostWithoutSubtitlesUsesTheFinder() {
        OnlineSettings.init(ctx)
        dev.asfakul.yumeiro.online.subtitles.SubDL.baseForTest = "$base/subdl"
        // Item 51 searches the public keyless sites too; run 46328008084 took a real SubtitleCat file instead of
        // the local one. Only the local site answers here.
        dev.asfakul.yumeiro.online.subtitles.SubtitleHub.keylessForTest = emptyList()
        log("download host hook=${setDl(base)}")
        OnlineSettings.setSubdlKey(ctx, "r28-local-key-$tag")
        playTelegram("🔥 Solo Leveling S01E03 English Sub #SoloLeveling", emptyList())
        val st = translateFromThePlayer("gr28_osub_b")
        log("GR28_OSUB b: $st searches=$searches zips=$zips")
        assertTrue("translation finished: $st", st is SubtitleTranslate.Status.Ready)
        val q = searches.firstOrNull { it.contains("film_name") } ?: searches.firstOrNull().orEmpty()
        assertTrue("the finder was asked for the post's title: $searches", q.contains("film_name=Solo%20Leveling") || q.contains("film_name=Solo+Leveling"))
        assertTrue("…for season 1 episode 3: $q", q.contains("season_number=1") && q.contains("episode_number=3"))
        assertEquals("the English file was downloaded once", 1, zips)
        waitTrack("the Bengali track is on")
        keepsPlaying("after the Bengali track", moveMs = 3_000L)
        log("GR28_OSUB_RESULT_B PASS")
    }
}
