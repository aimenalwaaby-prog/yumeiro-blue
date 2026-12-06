/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.anime.AniSkip
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.MediaMux
import dev.asfakul.yumeiro.online.download.OfflineSkips
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r37 item 22 on a device, through the real app: a download saved with two audio tracks (joined by the app's
 * MediaMuxer), English and French subtitle files and intro times plays from Downloads with English subtitles on,
 * both audio tracks offered, and the Skip intro button jumping over the intro, all from the files alone.
 * Log tag YuOfflineDl, OFFLINE_CASE / OFFLINE_RESULT.
 */
@RunWith(AndroidJUnit4::class)
class OfflineDownloadTracksDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext.applicationContext
    private fun log(s: String) = Log.i("YuOfflineDl", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("offline_dl_$what".replace(' ', '_'))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }

    private val item = OnlineDownloads.Item(
        "r37-offline-1", "R37 Offline Show", "R37Api", "u-r37", "Episode 1", null, emptyMap(), "", false, emptyMap(), "Ep 1.mp4",
        status = OnlineDownloads.Status.DONE, bytes = 4096, total = 4096, kind = OnlineDownloads.Kind.EPISODE, folder = "R37 Offline Show", order = 0,
        finishedAt = System.currentTimeMillis() - 60_000, quality = "720p",
    )
    private var before: List<OnlineDownloads.Item> = emptyList()
    private var autoBefore = false
    private var skipBefore = true
    private var tipsBefore = true

    private fun asset(name: String, to: File) = inst.context.assets.open(name).use { i -> to.outputStream().use { i.copyTo(it) } }

    @Before fun setUp() {
        DownloadSettings.init(ctx); OnlineDownloads.ensureLoaded(ctx); OnlineSettings.init(ctx)
        tipsBefore = DownloadSettings.showTips.value; DownloadSettings.setShowTips(ctx, false)
        autoBefore = OnlineSettings.autoSkip.value; skipBefore = OnlineSettings.skipIntro.value
        OnlineSettings.setAutoSkip(ctx, false); OnlineSettings.setSkipIntro(ctx, true)
        before = OnlineDownloads.items.value
        val out = OnlineDownloads.fileOf(ctx, item)
        out.parentFile?.mkdirs()
        val tmp = File(ctx.cacheDir, "r37-offline").apply { deleteRecursively(); mkdirs() }
        val v = File(tmp, "v.mp4").also { asset("yt_video_only.mp4", it) }
        val en = File(tmp, "en.m4a").also { asset("yt_audio_only.m4a", it) }
        val ja = File(tmp, "ja.m4a").also { asset("yt_audio_only.m4a", it) }
        // The app's own join: one video, the dub and the original.
        MediaMux.mergeAll(v, listOf(MediaMux.Audio(en, "en"), MediaMux.Audio(ja, "ja")), out, webm = false)
        tmp.deleteRecursively()
        val dir = out.parentFile!!
        File(dir, "Ep 1.English.vtt").writeText("WEBVTT\n\n00:00.000 --> 00:30.000\nHello offline\n")
        File(dir, "Ep 1.French.vtt").writeText("WEBVTT\n\n00:00.000 --> 00:30.000\nBonjour hors ligne\n")
        OfflineSkips.fileOf(out).writeText(OfflineSkips.encode(listOf(AniSkip.Segment(AniSkip.Kind.INTRO, 1_500, 9_000))))
        OnlineDownloads.setItemsForTest(ctx, listOf(item.copy(bytes = out.length(), total = out.length())))
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { OnlineDownloads.removeFiles(OnlineDownloads.fileOf(ctx, item)) }
        OnlineDownloads.setItemsForTest(ctx, before)
        OnlineSettings.setAutoSkip(ctx, autoBefore); OnlineSettings.setSkipIntro(ctx, skipBefore)
        DownloadSettings.setShowTips(ctx, tipsBefore)
    }

    @Test fun aDownloadPlaysOfflineWithEnglishSubtitlesEveryAudioAndSkip() {
        // a: the joined file holds one video and both audio tracks, each with its language.
        val file = OnlineDownloads.fileOf(ctx, item)
        val ex = MediaExtractor().apply { setDataSource(file.absolutePath) }
        val tracks = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
        ex.release()
        val audio = tracks.filter { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
        val langs = audio.map { if (it.containsKey(MediaFormat.KEY_LANGUAGE)) it.getString(MediaFormat.KEY_LANGUAGE) else null }
        log("OFFLINE_CASE a tracks=${tracks.map { it.getString(MediaFormat.KEY_MIME) }} audioLangs=$langs")
        assertEquals("one video + two audio", 3, tracks.size)
        assertEquals(listOf("eng", "jpn"), langs)

        // b: opened from Downloads as a person does.
        FirstRun.toTabs(rule)
        rule.runOnUiThread { DownloadsNav.open() }
        wait("downloads page") { has("downloads_screen") }
        wait("show folder", 15_000) { hasText("R37 Offline Show") }
        if (!has("library_download")) rule.onAllNodesWithText("R37 Offline Show", substring = true, useUnmergedTree = true)[0].performClick()
        wait("episode row", 15_000) { has("library_download") }
        rule.onAllNodesWithTag("library_download", true)[0].performClick()
        wait("player plays the file", 30_000) { onPlayer { it.isPlaying } == true }

        // c: every audio track is offered and English subtitles are on by default.
        wait("tracks known", 15_000) { (onPlayer { p -> p.currentTracks.groups.count { it.type == C.TRACK_TYPE_AUDIO } } ?: 0) >= 2 }
        val audioLangs = onPlayer { p -> p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.map { it.getTrackFormat(0).language } }
        log("OFFLINE_CASE c player audio=$audioLangs")
        assertEquals("both audio tracks play offline", 2, audioLangs?.size)
        assertTrue("languages kept: $audioLangs", audioLangs!!.any { it?.startsWith("en") == true } && audioLangs.any { it?.startsWith("ja") == true })
        wait("English subtitles on", 15_000) {
            onPlayer { p -> p.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected && (0 until it.length).any { i -> it.isTrackSelected(i) && it.getTrackFormat(i).language?.startsWith("en") == true } } } == true
        }
        val textCount = onPlayer { p -> p.currentTracks.groups.count { it.type == C.TRACK_TYPE_TEXT } }
        log("OFFLINE_CASE c text groups=$textCount")
        assertTrue("both subtitle files offered: $textCount", (textCount ?: 0) >= 2)

        // d: Skip intro from the saved times, with no network needed.
        wait("Skip intro button", 20_000) { has("online_skip") }
        FirstRun.shot("offline_dl_skip")
        rule.onAllNodesWithTag("online_skip", true)[0].performClick()
        wait("jumped over the intro", 10_000) { (onPlayer { it.currentPosition } ?: 0L) >= 8_500L }
        log("OFFLINE_CASE d position=${onPlayer { it.currentPosition }}")
        log("OFFLINE_RESULT PASS")
    }
}
