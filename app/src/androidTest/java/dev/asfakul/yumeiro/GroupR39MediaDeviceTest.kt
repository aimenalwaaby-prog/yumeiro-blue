/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.AccessLadder
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.PlaylistDownload
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloads
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtPrefs
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.File

/**
 * r39 re-verification of r37 items 11, 12, 17, 18 and 28 on a real phone / TV emulator.
 *  a item 11: a small YouTube thumbnail address (mqdefault) loads through the app's image loader as the full
 *    1280×720 frame (real i.ytimg.com request).
 *  b item 12: a YouTube video offering H.264, VP9 and AV1 shows a "Video codec" row in the download popup;
 *    picking VP9 queues the VP9 stream. (CI IPs get YouTube's bot wall, so the video's stream list is built
 *    locally, as in YtQualityOfflineDeviceTest; the popup and the queue are the real ones.)
 *  c item 17: a source without an audio track, and one with only silence, each move to the next source by
 *    themselves; a source with sound stays.
 *  d item 18: playlist songs are queued for the phone's Music folder; a saved song shows on YouTube Music's
 *    Downloaded shelf and plays with the network off.
 *  e item 28: Settings → YouTube has an Audio format row that changes the download format; YouTube Home can
 *    be pulled down to refresh (phone; touch gesture).
 * Log tag YuR39Media; a line "R39MEDIA_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39MediaDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private var server: MockWebServer? = null
    private val tag = System.nanoTime().toString().takeLast(6)
    private val queued = mutableListOf<String>()
    private var netOff = false
    private var formatBefore: YtDownloadOptions.AudioFormat? = null

    private fun log(s: String) = Log.i("YuR39Media", s)
    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun click(t: String) { wait("tag $t") { has(t) }; rule.onAllNodesWithTag(t, true)[0].performClick(); settle() }
    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    /** Records the music player every 200 ms on its own thread's turn, so a busy screen can't hide playback from the test. */
    private class PlayRecorder(private val inst: android.app.Instrumentation, private val ctx: android.content.Context) {
        @Volatile var maxPlayingPos = 0L
        @Volatile var uri = ""
        @Volatile var running = true
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        private val tick = object : Runnable {
            override fun run() {
                if (!running) return
                runCatching {
                    val p = dev.asfakul.yumeiro.service.PlaybackService.getOrCreatePlayer(ctx)
                    if (p.isPlaying) { maxPlayingPos = maxOf(maxPlayingPos, p.currentPosition); uri = p.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty() }
                }
                main.postDelayed(this, 200)
            }
        }
        fun start() = main.post(tick)
        fun reset() { maxPlayingPos = 0L }
        fun stop() { running = false }
    }
    /** The music service's own player: (playing, position ms, media address). */
    private fun music(): Triple<Boolean, Long, String> {
        var r = Triple(false, 0L, "")
        inst.runOnMainSync {
            val p = dev.asfakul.yumeiro.service.PlaybackService.getOrCreatePlayer(ctx)
            r = Triple(p.isPlaying, p.currentPosition, p.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty())
        }
        return r
    }
    private fun tv() = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK) || has("tv_nav_rail")

    @After fun tearDown() {
        if (netOff) { FirstRun.shell("svc wifi enable"); FirstRun.shell("svc data enable") }
        runCatching {
            rule.runOnUiThread {
                vm().closeVideoPlayer()
                OnlineSession.end(); dev.asfakul.yumeiro.player.PlaybackSession.releaseNow()
            }
        }
        runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        queued.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        formatBefore?.let { runCatching { YtPrefs.setAudioFormat(ctx, it) } }
        runCatching { SourceHub.remove(BRIDGE) }
        runCatching { OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd)) }
        runCatching { server?.close() }
    }

    @Test fun a_item11_smallYouTubeThumbnailLoadsFullResolution() = runBlocking<Unit> {
        FirstRun.toTabs(rule)
        // A long-standing public video with a maxres frame.
        val small = "https://i.ytimg.com/vi/aqz-KE-bpKQ/mqdefault.jpg"
        val r = ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(small).size(Size.ORIGINAL).allowHardware(false).build())
        log("a result=${r::class.simpleName} ${(r as? SuccessResult)?.drawable?.let { "${it.intrinsicWidth}x${it.intrinsicHeight}" }}")
        assumeTrue("i.ytimg.com not reachable from this emulator", r is SuccessResult)
        val d = (r as SuccessResult).drawable
        assertTrue("full-resolution frame, not 320×180: ${d.intrinsicWidth}x${d.intrinsicHeight}", d.intrinsicWidth >= 1200 && d.intrinsicHeight >= 675)
        log("R39MEDIA_RESULT_A PASS ${d.intrinsicWidth}x${d.intrinsicHeight}")
    }

    private fun stream(n: Int, w: Int, h: Int, codec: String, fmt: MediaFormat) = VideoStream.Builder()
        .setId("$n").setContent("https://invalid.example/yumeiro-r39/v$n", true)
        .setMediaFormat(fmt).setIsVideoOnly(true).setResolution("${h}p")
        .setItagItem(ItagItem.getItag(n).apply { width = w; height = h; setCodec(codec); bitrate = h * 2_000 }).build()

    @Test fun b_item12_downloadPopupOffersEveryCodec() {
        FirstRun.toTabs(rule)
        val id = "YumeiroR39c"
        val info = StreamInfo(0, YouTube.watchUrl(id), YouTube.watchUrl(id), StreamType.VIDEO_STREAM, id, "Yu R39 codecs", 0)
        info.videoOnlyStreams = listOf(
            stream(137, 1920, 1080, "avc1.640028", MediaFormat.MPEG_4), stream(248, 1920, 1080, "vp9", MediaFormat.WEBM),
            stream(399, 1920, 1080, "av01.0.08M.08", MediaFormat.MPEG_4), stream(136, 1280, 720, "avc1.4d401f", MediaFormat.MPEG_4),
        )
        info.videoStreams = emptyList()
        info.audioStreams = listOf(AudioStream.Builder().setId("140").setContent("https://invalid.example/yumeiro-r39/a140", true)
            .setMediaFormat(MediaFormat.M4A).setAverageBitrate(128).setItagItem(ItagItem.getItag(140)).build(),
            // YouTube always pairs VP9 (WebM) video with Opus (WebM) audio.
            AudioStream.Builder().setId("251").setContent("https://invalid.example/yumeiro-r39/a251", true)
                .setMediaFormat(MediaFormat.WEBMA_OPUS).setAverageBitrate(160).setItagItem(ItagItem.getItag(251)).build())
        val choices = YtDownloads.options(info)
        log("b choices=${choices.map { "${it.label}/${it.codec}/${it.videoItag}" }}")
        assertTrue("H.264, VP9 and AV1 offered: ${choices.map { it.codec }}", listOf("H.264", "VP9", "AV1").all { c -> choices.any { it.codec == c } })
        val item = YtItem(id = id, url = YouTube.watchUrl(id), title = "Yu R39 codecs $tag", channel = "Yumeiro")
        rule.runOnUiThread { dev.asfakul.yumeiro.ui.screens.online.askYouTubeInSharedPopup(ctx, item, choices) }
        wait("download popup with a Video codec row") { has("download_track_codec") }
        val labels = runCatching {
            rule.onAllNodes(SemanticsMatcher("codec chip") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("download_track_codec_") == true }, true)
                .fetchSemanticsNodes().map { n -> n.config.getOrNull(SemanticsProperties.TestTag) to (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "") }
        }.getOrDefault(emptyList())
        log("b chips=$labels")
        FirstRun.shot("r39_media_b_codecs")
        // Chips: 0 = Auto, then the codecs in offer order.
        val offer = dev.asfakul.yumeiro.online.download.YtOneSheet.offer(choices, false)
        val vp9 = offer.codecs.indexOf("VP9")
        assertTrue("VP9 chip", vp9 >= 0)
        click("download_track_codec_${vp9 + 1}")
        click("download_confirm_start")
        wait("a download was queued") { OnlineDownloads.items.value.any { it.ytId == id } }
        val q = OnlineDownloads.items.value.first { it.ytId == id }
        queued += q.id
        log("b queued videoItag=${q.videoItag} audioItag=${q.audioItag}")
        assertEquals("the VP9 stream was queued", 248, q.videoItag)
        log("R39MEDIA_RESULT_B PASS")
    }

    open class Site(override var name: String, override var mainUrl: String, private val links: List<Pair<String, Int>>) : MainAPI() {
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(listOf(newTvSeriesSearchResponse("Yu R39 Sound", "$mainUrl/show", TvType.TvSeries)), false)
        override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items
        override suspend fun load(url: String): LoadResponse {
            app.get(url)
            return newTvSeriesLoadResponse("Yu R39 Sound", url, TvType.TvSeries, listOf(newEpisode("$mainUrl/e1", { name = "Ep 1"; episode = 1; season = 1 }, false)))
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            links.forEachIndexed { i, (file, q) -> callback(newExtractorLink(name, "$name ${i + 1}", "$mainUrl/$file") { referer = mainUrl; quality = q }) }
            return true
        }
    }

    private fun clipServer(): String {
        val bytes = listOf("yumeiro_test_clip.mp4", "r39_no_audio_track.mp4", "r39_silent_audio.mp4").associateWith { a -> inst.context.assets.open(a).use { it.readBytes() } }
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = request.url.encodedPath.substringAfterLast('/')
                val b = bytes[name] ?: return MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html>ok</html>").build()
                return MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body(Buffer().write(b)).build()
            }
        }
        s.start(); server = s
        return "http://${s.hostName}:${s.port}"
    }

    /** Plays a title whose first source is [first] (1080p) and second the clip with sound (720p); returns the url played after [ms]. */
    private fun playSources(base: String, site: String, first: String, ms: Long): String? {
        val api = Site("$site $tag", base, listOf(first to Qualities.P1080.value, "yumeiro_test_clip.mp4" to Qualities.P720.value))
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        PlaybackDiagnostics.reset("")
        val detail = runBlocking { OnlineRepository.load(api, "$base/show", force = true) }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, version = "", episodeIndex = 0, resumeMs = 0L) }
        wait("first source plays", 90_000) { PlaybackDiagnostics.state.value.firstFrame && OnlineSession.state.value?.phase == OnlineSession.Phase.PLAYING }
        val start = OnlineSession.state.value?.link?.url
        log("c $first started on $start")
        assertTrue("starts on the first source ($first): $start", start?.endsWith("/$first") == true)
        val end = SystemClock.uptimeMillis() + ms
        var tick = 0
        while (SystemClock.uptimeMillis() < end) {
            if (OnlineSession.state.value?.link?.url?.endsWith("/$first") == false) break
            if (tick++ % 4 == 0) PlaybackDiagnostics.state.value.let { d ->
                log("c watch state=${d.state} first=${d.firstFrame} tracks=${d.audioTracks} live=${d.live} pos=${d.positionMs} " +
                    "heardMs=${dev.asfakul.yumeiro.player.SilenceWatch.heardMs} loud=${dev.asfakul.yumeiro.player.SilenceWatch.heardSound} " +
                    "phase=${OnlineSession.state.value?.phase} kind=${OnlineSession.state.value?.detail?.kind}")
            }
            // Compose tests run effect timers on a virtual clock: move it with real time, as on a phone.
            rule.mainClock.advanceTimeBy(500)
            settle(500)
        }
        return OnlineSession.state.value?.link?.url
    }

    /** A clip that ends asks "How was it?"; later steps need the screen. */
    private fun dismissFeedback() {
        repeat(3) { if (has("taste_feedback_sheet")) { androidx.test.espresso.Espresso.pressBackUnconditionally(); settle(600) } }
    }

    private fun stopPlayer() {
        rule.runOnUiThread { vm().closeVideoPlayer(); OnlineSession.end(); dev.asfakul.yumeiro.player.PlaybackSession.releaseNow() }
        runCatching { rule.waitUntil(10_000) { OnlineSession.state.value == null } }
        SourceHub.remove(BRIDGE)
        settle()
        dismissFeedback()
    }

    @Test fun c_item17_sourceWithoutSoundMovesToTheNext() {
        FirstRun.toTabs(rule)
        AccessLadder.forgetLearned()
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.OFF)
        val base = clipServer()
        // No audio track at all: next source within a few seconds of the first frame.
        val noTrack = playSources(base, "YuR39 NoTrack", "r39_no_audio_track.mp4", 30_000)
        log("c no-track → $noTrack")
        assertTrue("moved to the source with sound: $noTrack", noTrack?.endsWith("/yumeiro_test_clip.mp4") == true)
        wait("the next source plays", 60_000) { PlaybackDiagnostics.state.value.firstFrame && OnlineSession.state.value?.phase == OnlineSession.Phase.PLAYING }
        FirstRun.shot("r39_media_c_no_track")
        stopPlayer()
        // An audio track with only silence: next source after the silent stretch.
        val silent = playSources(base, "YuR39 Silent", "r39_silent_audio.mp4", 40_000)
        log("c silent → $silent")
        assertTrue("moved on from the silent source: $silent", silent?.endsWith("/yumeiro_test_clip.mp4") == true)
        stopPlayer()
        // Control: a source with sound stays.
        val api = Site("YuR39 Sound $tag", base, listOf("yumeiro_test_clip.mp4" to Qualities.P1080.value, "r39_silent_audio.mp4" to Qualities.P720.value))
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches(); PlaybackDiagnostics.reset("")
        val detail = runBlocking { OnlineRepository.load(api, "$base/show", force = true) }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, version = "", episodeIndex = 0, resumeMs = 0L) }
        wait("sound source plays", 90_000) { PlaybackDiagnostics.state.value.firstFrame }
        repeat(18) { rule.mainClock.advanceTimeBy(500); settle(500) }
        val kept = OnlineSession.state.value?.link?.url
        log("c with sound kept=$kept heard=${dev.asfakul.yumeiro.player.SilenceWatch.heardSound}")
        assertTrue("a source with sound is kept: $kept", kept?.endsWith("/yumeiro_test_clip.mp4") == true)
        log("R39MEDIA_RESULT_C PASS")
    }

    @Test fun d_item18_playlistSongsToMusicAndSavedSongsPlayOffline() {
        FirstRun.toTabs(rule)
        dismissFeedback()
        OnlineDownloads.ensureLoaded(ctx)
        val ids = listOf("YuR39s1$tag".take(11).padEnd(11, 'x'), "YuR39s2$tag".take(11).padEnd(11, 'y'))
        val n = OnlineDownloads.enqueueYouTubeBatch(ctx, ids.mapIndexed { i, id -> PlaylistDownload.Track(id, "Yu R39 Song ${i + 1} $tag", "Yumeiro", null) }, true)
        val items = OnlineDownloads.items.value.filter { it.ytId in ids }
        queued += items.map { it.id }
        log("d queued=$n toMusic=${items.map { it.toMusic }}")
        assertEquals(2, items.size)
        assertTrue("playlist songs go to the phone's Music folder", items.all { it.toMusic })
        // Song 1 finished (the real download needs YouTube; its file is put in place here).
        val song = items.first { it.ytId == ids[0] }
        items.forEach { runCatching { OnlineDownloads.pause(ctx, it.id) } }
        settle(1_000)
        val f = OnlineDownloads.fileOf(ctx, song)
        f.parentFile?.mkdirs()
        inst.context.assets.open("yt_audio_only.m4a").use { i -> f.outputStream().use { i.copyTo(it) } }
        OnlineDownloads.finished(song.id, f.length())
        assertNotNull("the saved copy is found", OnlineDownloads.savedSongUri(ctx, ids[0]))
        // YouTube Music: a Downloaded shelf with the song.
        FirstRun.scrollTo(rule, "quick_card_ytmusic"); FirstRun.tapVisible(rule, "quick_card_ytmusic")
        wait("YouTube Music Downloaded shelf", 60_000) { has("ytmusic_downloaded") }
        FirstRun.shot("r39_media_d_downloaded")
        // The worker's last step: a playlist song is published to the phone's Music (device music library).
        val done = OnlineDownloads.items.value.first { it.id == song.id }
        val published = dev.asfakul.yumeiro.online.download.YtDownloads.afterDownload(ctx, done, f)
        log("d published=$published")
        assertNotNull("the playlist song is put in the phone's Music", published)
        ctx.contentResolver.query(published!!, arrayOf(android.provider.MediaStore.Audio.Media.IS_MUSIC, android.provider.MediaStore.MediaColumns.RELATIVE_PATH), null, null, null).use { c ->
            assertTrue("in MediaStore", c != null && c.moveToFirst())
            log("d mediastore isMusic=${c!!.getInt(0)} path=${c.getString(1)}")
            assertTrue("listed as music under Music/: ${c.getString(1)}", c.getInt(0) != 0 && c.getString(1).startsWith("Music/"))
        }
        assertEquals("the saved copy now points at the phone's file", published, OnlineDownloads.savedSongUri(ctx, ids[0]))
        // Play it from the Downloaded shelf, then take the network away: it keeps playing from the phone's file.
        dismissFeedback()
        runCatching { rule.onNodeWithTag("youtube_music_list", true).performScrollToNode(androidx.compose.ui.test.hasTestTag("ytmusic_downloaded")) }; settle(600)
        val cover = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("ytmusic_cover") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("ytmusic_downloaded")), true)
        val rec = PlayRecorder(inst, ctx).also { it.start() }
        cover[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        wait("the saved song plays", 45_000) { rec.maxPlayingPos > 300 }
        log("d recorded=${rec.maxPlayingPos} ${rec.uri} player=${music()} vm playing=${vm().playbackState.value.isPlaying} pos=${vm().playbackPositionMs.value}")
        val uri = vm().playbackState.value.currentTrack?.uri.orEmpty()
        log("d playing=${vm().playbackState.value.currentTrack?.title} uri=$uri")
        // A YouTube song keeps its mtyt://v/<id> address; YouTubeAudioDataSource opens the saved copy for it
        // (savedSongUri) before any network. The id here is made up, so YouTube could never stream it: it playing at
        // all, and on with the network off, is the saved file playing.
        assertTrue("the saved YouTube song is the one playing: $uri", uri == "mtyt://v/${ids[0]}" || uri.startsWith("content:") || uri.startsWith("file:"))
        assertEquals("its address opens the phone's file", published, OnlineDownloads.savedSongUri(ctx, ids[0]))
        FirstRun.shell("svc wifi disable"); FirstRun.shell("svc data disable"); netOff = true
        settle(1_000)
        // The fixture song is 12 s long; with the network off it is started again from the top, which opens it once
        // more through YouTubeAudioDataSource (mtyt:// → the saved copy) while offline.
        inst.runOnMainSync { dev.asfakul.yumeiro.service.PlaybackService.getOrCreatePlayer(ctx).let { it.seekTo(0); it.play() } }
        rec.reset()
        wait("still playing offline", 20_000) { rec.maxPlayingPos > 1_500 }
        log("d offline played to ${rec.maxPlayingPos} ms from ${rec.uri}")
        rec.stop()
        FirstRun.shot("r39_media_d_offline")
        FirstRun.shell("svc wifi enable"); FirstRun.shell("svc data enable"); netOff = false
        log("R39MEDIA_RESULT_D PASS")
    }

    @Test fun e_item28_audioFormatSettingAndPullToRefresh() {
        FirstRun.toTabs(rule)
        dismissFeedback()
        YtPrefs.init(ctx)
        formatBefore = YtPrefs.audioFormat.value
        SettingsLaunch.request(SettingsCatalog.Category.YOUTUBE)
        FirstRun.clickTag(rule, "nav_tab_settings"); settle()
        wait("Settings → YouTube") { has("settings_page_youtube") }
        dismissFeedback()
        if (!has("yt_settings_playback")) { FirstRun.tapVisible(rule, "settings_open_youtube"); settle() }
        wait("YouTube settings page") { has("yt_settings_playback") }
        FirstRun.scrollTo(rule, "yt_set_audio_format_OPUS")
        wait("Audio format row") { has("yt_set_audio_format_OPUS") }
        // On a TV screen the row sits below the fold (the remote's focus scrolls to it); the option's own click action
        // is used so the tap can't land off screen.
        rule.onAllNodesWithTag("yt_set_audio_format_OPUS", true)[0].let { n ->
            runCatching { n.performScrollTo() }; settle(400); n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }
        settle()
        wait("Opus saved") { YtPrefs.audioFormat.value == YtDownloadOptions.AudioFormat.OPUS }
        assertEquals(YtDownloadOptions.AudioFormat.OPUS, YtPrefs.downloadPref().audioFormat)
        assertEquals("webm", YtDownloadOptions.autoAudioChoice(YtPrefs.downloadPref().audioFormat).container)
        FirstRun.shot("r39_media_e_audio_format")
        rule.onAllNodesWithTag("yt_set_audio_format_M4A", true)[0].let { n ->
            runCatching { n.performScrollTo() }; settle(400); n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }
        settle()
        wait("M4A saved") { YtPrefs.audioFormat.value == YtDownloadOptions.AudioFormat.M4A }
        if (tv()) { log("R39MEDIA_RESULT_E PASS (TV: settings part; pull-to-refresh is a touch gesture)"); return }
        repeat(4) { if (!FirstRun.hasNav(rule, "nav_tab_settings")) { androidx.test.espresso.Espresso.pressBackUnconditionally(); settle(600) } }
        FirstRun.toTabs(rule)
        FirstRun.scrollTo(rule, "quick_card_youtube"); FirstRun.tapVisible(rule, "quick_card_youtube")
        wait("YouTube Home", 60_000) { has("youtube_home_refresh") }
        settle(3_000)
        fun state() = runCatching { rule.onAllNodesWithTag("youtube_home_refresh", true)[0].fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription) }.getOrNull()
        rule.onAllNodesWithTag("youtube_home_refresh", true)[0].performTouchInput { swipeDown(startY = top + 40f, endY = bottom * 0.7f, durationMillis = 400) }
        var saw = false
        val end = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < end) { if (state() == "Refreshing") { saw = true; break }; SystemClock.sleep(50) }
        log("e refreshing seen=$saw")
        assertTrue("pull down starts a refresh", saw)
        wait("refresh finishes", 90_000) { state() == "Idle" }
        log("R39MEDIA_RESULT_E PASS")
    }

    private companion object { const val BRIDGE = "yu-r39-media" }
}
