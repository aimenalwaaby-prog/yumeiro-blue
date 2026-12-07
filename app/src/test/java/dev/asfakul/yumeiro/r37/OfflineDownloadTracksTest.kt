/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.anime.AniSkip
import dev.asfakul.yumeiro.online.anime.AnimeSync
import dev.asfakul.yumeiro.online.download.DashGrab
import dev.asfakul.yumeiro.online.download.DownloadTracks
import dev.asfakul.yumeiro.online.download.HlsDownloader
import dev.asfakul.yumeiro.online.download.MediaMux
import dev.asfakul.yumeiro.online.download.OfflineSkips
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.SeekMarks
import dev.asfakul.yumeiro.ui.screens.downloads.TrackPicker
import dev.asfakul.yumeiro.ui.screens.downloads.subtitleSidecars
import dev.asfakul.yumeiro.ui.screens.online.OfflineSkipOverlay
import dev.asfakul.yumeiro.ui.screens.video.PlayerHandle
import dev.asfakul.yumeiro.ui.screens.video.SubtitleOptionsDialog
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * r37 item 22 (owner): every download keeps its subtitles (English first, "No subtitle" when there are none), all its
 * audio tracks (dub and original), and its intro / outro times, so Skip works on the downloaded file.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class OfflineDownloadTracksTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private var server: MockWebServer? = null

    private val anime = OnlineDetail(
        "Demo", "https://x/a", "Frieren", OnlineKind.ANIME, "Anime", null, null, emptyMap(), null, 2023,
        emptyList(), null, null, null, null, emptyMap(), emptyMap(), emptyList(), malId = 52991,
    )
    private val show = anime.copy(name = "Show", kind = OnlineKind.SERIES, type = "TvSeries", malId = null, imdbId = "tt1234567")
    private val ep = OnlineEpisode("ep-3", null, 2, 3, null, null, 24)
    private val len = 1_440_000L
    private val intro = AniSkip.Segment(AniSkip.Kind.INTRO, 60_000, 150_000, len)
    private val outro = AniSkip.Segment(AniSkip.Kind.OUTRO, 1_300_000, 1_390_000, len)

    @Before fun clean() { SeekMarks.clear(); OnlineSettings.setSkipIntro(ctx, true); OnlineSettings.setAutoSkip(ctx, false) }
    @After fun after() { SeekMarks.clear(); AnimeSync.clearOffline(OfflineSkips.keyOf("download:t")); runCatching { server?.close() } }

    // ---- subtitles ----

    @Test fun everyDownloadSavesSubtitlesByDefault() {
        val item = OnlineDownloads.Item("x", "T", "Link", "", null, null, emptyMap(), "https://v/x.mp4", false, emptyMap(), "x.mp4")
        assertEquals("a new download keeps every subtitle", DownloadTracks.SUBS_ALL, item.subsPref)
        val old = OnlineDownloads.json(item).apply { remove("sPref") }
        assertEquals("a download listed before this keeps them too", DownloadTracks.SUBS_ALL, OnlineDownloads.from(old)!!.subsPref)
        assertEquals("None picked stays None", DownloadTracks.SUBS_NONE, OnlineDownloads.from(OnlineDownloads.json(item.copy(subsPref = DownloadTracks.SUBS_NONE)))!!.subsPref)
    }

    @Test fun subtitleLabelsGetALanguageSoEnglishIsPickedFirst() {
        assertEquals("en", DownloadTracks.languageOf("English"))
        assertEquals("en", DownloadTracks.languageOf("English (CC)"))
        assertEquals("en", DownloadTracks.languageOf("eng"))
        assertEquals("en", DownloadTracks.languageOf("en"))
        assertEquals("pt-BR", DownloadTracks.languageOf("pt-BR"))
        assertEquals("ja", DownloadTracks.languageOf("Japanese - Original"))
        assertEquals("es", DownloadTracks.languageOf("Spanish (Latin)"))
        assertNull(DownloadTracks.languageOf("Signs"))
        assertNull(DownloadTracks.languageOf("und"))
        assertNull(DownloadTracks.languageOf(""))
        val dir = Files.createTempDirectory("subs").toFile()
        val video = File(dir, "Ep 1.mp4").apply { writeText("v") }
        File(dir, "Ep 1.English.vtt").writeText("WEBVTT"); File(dir, "Ep 1.French.srt").writeText("1")
        val subs = subtitleSidecars(video)
        assertEquals(mapOf("English" to "en", "French" to "fr"), subs.associate { it.label to it.language })
        dir.deleteRecursively()
    }

    @Test fun thePopupSaysNoSubtitleWhenTheSourceHasNone() {
        rule.setContent { MTPlayerTheme { TrackPicker(DownloadTracks.Offer(heights = listOf(1080, 720)), null, {}, DownloadTracks.SUBS_ALL, {}) } }
        rule.waitForIdle()
        assertTrue(has("download_track_no_subs"))
        assertFalse(has("download_track_subs_0"))
    }

    @Test fun thePopupStartsWithAllSubtitlesEvenWithOne() {
        var subs = ""
        rule.setContent { MTPlayerTheme { TrackPicker(DownloadTracks.Offer(subtitles = listOf("English")), null, {}, DownloadTracks.SUBS_ALL, { subs = it }) } }
        rule.waitForIdle()
        // None, English, All: the picked "All" is shown as a chip.
        assertTrue(has("download_track_subs_2"))
        assertFalse(has("download_track_no_subs"))
        assertEquals("", subs)
    }

    @Test fun thePlayerCaptionsMenuSaysNoSubtitle() {
        rule.setContent {
            MTPlayerTheme {
                SubtitleOptionsDialog(subtitleTracks = emptyList(), isSubtitlesDisabled = true, externalSubtitleName = null, subtitleDelayMs = 0,
                    onPickExternalFile = {}, onSelectInternalTrack = { _, _ -> }, onDisableSubtitles = {}, onAdjustDelay = {}, onDismiss = {})
            }
        }
        rule.waitForIdle()
        assertTrue(has("no_subtitle_item"))
    }

    // ---- audio tracks ----

    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio/en.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese, original",LANGUAGE="ja",URI="audio/ja.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Español",URI="audio/es.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="low",NAME="English",LANGUAGE="en",URI="audio/low-en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,AUDIO="aud"
        v/1080.m3u8
    """.trimIndent()

    @Test fun hlsKeepsEveryAudioTrackOfTheVariantPickedFirst() {
        val base = "https://cdn.example.com/show/master.m3u8"
        val all = HlsDownloader.audioRenditions(master, base, "https://cdn.example.com/show/v/1080.m3u8", "Japanese, original")
        assertEquals(listOf("audio/ja.m3u8", "audio/en.m3u8", "audio/es.m3u8").map { "https://cdn.example.com/show/$it" }, all.map { it.first })
        assertEquals(listOf("ja", "en", null), all.map { it.second })
        val dflt = HlsDownloader.audioRenditions(master, base, "https://cdn.example.com/show/v/1080.m3u8")
        assertEquals("the default first", "https://cdn.example.com/show/audio/en.m3u8", dflt.first().first)
        assertTrue("another group's audio is not joined", dflt.none { "low-en" in it.first })
        assertEquals("one-rendition helper unchanged", dflt.first().first, HlsDownloader.audioRendition(master, base, "https://cdn.example.com/show/v/1080.m3u8"))
    }

    @Test fun hlsSavesEveryAudioAndJoinsThemInOneFile() = runBlocking {
        val s = MockWebServer().also { server = it }
        fun media(name: String) = "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\n$name-1.ts\n#EXTINF:4,\n$name-2.ts\n#EXT-X-ENDLIST"
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                val body = when {
                    p == "/show/master.m3u8" -> master
                    p == "/show/v/1080.m3u8" -> media("v")
                    p == "/show/audio/en.m3u8" -> media("en")
                    p == "/show/audio/ja.m3u8" -> media("ja")
                    p == "/show/audio/es.m3u8" -> return MockResponse.Builder().code(404).build()
                    p.endsWith(".ts") -> p.substringAfterLast('/')
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().body(body).build()
            }
        }
        s.start()
        val dir = Files.createTempDirectory("hls").toFile()
        val out = File(dir, "Ep 1.mp4.part")
        var joined: List<MediaMux.Audio> = emptyList()
        var videoBytes = ""
        var audioBytes: List<String> = emptyList()
        HlsDownloader(OkHttpClient(), emptyMap()).download(s.url("/show/master.m3u8").toString(), out,
            join = { v, a, o -> videoBytes = v.readText(); joined = a; audioBytes = a.map { it.file.readText() }; o.writeText("joined") }) { _, _ -> }
        assertEquals("v-1.tsv-2.ts", videoBytes)
        assertEquals("the default and the other language; a track that fails is left out", listOf("en", "ja"), joined.map { it.language })
        assertEquals(listOf("en-1.tsen-2.ts", "ja-1.tsja-2.ts"), audioBytes)
        assertTrue("side files removed after the join", dir.listFiles()!!.none { it.name.contains(".part.") })
        dir.deleteRecursively(); Unit
    }

    private fun mpd() = """<?xml version="1.0"?>
<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="PT8S" minBufferTime="PT2S" profiles="urn:mpeg:dash:profile:isoff-live:2011">
 <Period id="0" start="PT0S">
  <AdaptationSet contentType="video" mimeType="video/mp4">
   <SegmentTemplate timescale="1000" duration="4000" startNumber="1" initialization="v/${'$'}RepresentationID${'$'}/init.mp4" media="v/${'$'}RepresentationID${'$'}/${'$'}Number${'$'}.m4s"/>
   <Representation id="720" codecs="avc1.4d401f" width="1280" height="720" bandwidth="2500000"/>
  </AdaptationSet>
  <AdaptationSet contentType="audio" mimeType="audio/mp4" lang="ja">
   <Role schemeIdUri="urn:mpeg:dash:role:2011" value="main"/>
   <SegmentTemplate timescale="1000" duration="4000" startNumber="1" initialization="a/${'$'}RepresentationID${'$'}/init.mp4" media="a/${'$'}RepresentationID${'$'}/${'$'}Number${'$'}.m4s"/>
   <Representation id="ja" codecs="mp4a.40.2" audioSamplingRate="44100" bandwidth="128000"/>
  </AdaptationSet>
  <AdaptationSet contentType="audio" mimeType="audio/mp4" lang="en">
   <SegmentTemplate timescale="1000" duration="4000" startNumber="1" initialization="a/${'$'}RepresentationID${'$'}/init.mp4" media="a/${'$'}RepresentationID${'$'}/${'$'}Number${'$'}.m4s"/>
   <Representation id="en64" codecs="mp4a.40.2" audioSamplingRate="44100" bandwidth="64000"/>
   <Representation id="en128" codecs="mp4a.40.2" audioSamplingRate="44100" bandwidth="128000"/>
  </AdaptationSet>
 </Period>
</MPD>"""

    @Test fun dashKeepsOneAudioPerLanguage() {
        val p = DashGrab.plan(mpd(), "https://cdn.example/m.mpd", 720)
        assertEquals("ja", p.audio!!.language)
        assertEquals("the dub too, at its best bitrate", listOf("en" to 128000), p.moreAudio.map { it.language to it.bitrate })
    }

    @Test fun extensionAudioTracksAreAllKept() {
        val item = OnlineDownloads.Item("x", "T", "Link", "", null, null, emptyMap(), "https://v/x.mp4", false, emptyMap(), "x.mp4",
            audioUrl = "https://a/ja.m4a", moreAudio = listOf("https://a/en.m4a"))
        assertEquals(listOf("https://a/en.m4a"), OnlineDownloads.from(OnlineDownloads.json(item))!!.moreAudio)
        assertEquals("eng", MediaMux.iso3("en")); assertEquals("jpn", MediaMux.iso3("ja-JP")); assertNull(MediaMux.iso3("und"))
        assertEquals(4, MediaMux.MAX_AUDIO)
    }

    // ---- intro / outro skip ----

    @Test fun downloadsKeepWhatToLookTheSkipTimesUpWith() {
        val q = OfflineSkips.queryOf(anime, ep, 2)!!
        assertTrue(q.anime); assertEquals(52991, q.mal); assertEquals(3, q.episode)
        val t = OfflineSkips.queryOf(show, ep, 2)!!
        assertFalse(t.anime); assertEquals("tt1234567", t.imdb); assertEquals(2, t.season); assertEquals(3, t.episode)
        val movie = OfflineSkips.queryOf(show.copy(kind = OnlineKind.MOVIE), null, -1)!!
        assertNull(movie.episode); assertFalse(movie.tvEpisode)
        assertNull("nothing to look up", OfflineSkips.queryOf(show.copy(imdbId = null), ep, 2))
        assertEquals(q, OfflineSkips.parse(q.json()))
        val item = OnlineDownloads.Item("x", "T", "Link", "", null, null, emptyMap(), "https://v/x.mp4", false, emptyMap(), "x.mp4", skipQuery = q.json())
        assertEquals(q.json(), OnlineDownloads.from(OnlineDownloads.json(item))!!.skipQuery)
    }

    @Test fun theWorkerSavesTheTimesNextToTheFileAndDeletingRemovesThem() = runBlocking {
        val s = MockWebServer().also { server = it }
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath == "/v2/skip-times/777/3") MockResponse.Builder().body(
                    """{"found":true,"results":[{"interval":{"startTime":60,"endTime":150},"skipType":"op","episodeLength":1440},
                       {"interval":{"startTime":1300,"endTime":1390},"skipType":"ed","episodeLength":1440}]}""").build()
                else MockResponse.Builder().code(404).build()
        }
        s.start()
        // AniSkip's address points at the test server.
        val client = OkHttpClient.Builder().addInterceptor { c ->
            val u = c.request().url
            c.proceed(c.request().newBuilder().url(u.newBuilder().scheme("http").host(s.hostName).port(s.port).build()).build())
        }.build()
        val dir = Files.createTempDirectory("skips").toFile()
        val video = File(dir, "Ep 3.mp4").apply { writeText("v") }
        val q = OfflineSkips.queryOf(anime.copy(malId = 777), ep, 2)!!
        val item = OnlineDownloads.Item("x", "T", "Link", "", null, null, emptyMap(), "https://v/x.mp4", false, emptyMap(), video.name, skipQuery = q.json())
        assertTrue(OfflineSkips.save(client, item, video))
        assertEquals(listOf(intro, outro), OfflineSkips.read(video))
        assertFalse("no query: nothing", OfflineSkips.save(client, item.copy(skipQuery = null), File(dir, "Ep 4.mp4")))
        OnlineDownloads.removeFiles(video)
        assertFalse("removed with the video", OfflineSkips.fileOf(video).exists())
        dir.deleteRecursively(); Unit
    }

    @Test fun aDownloadedFileShowsSkipAndMarksFromItsSavedTimes() {
        AnimeSync.useOffline(OfflineSkips.keyOf("download:t"), listOf(intro, outro))
        val shown = androidx.compose.runtime.mutableStateOf(true)
        var pos = 70_000L
        val seeks = ArrayList<Long>()
        val handle = PlayerHandle(positionMs = { pos }, durationMs = { len }, seekTo = { seeks += it; pos = it })
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { if (shown.value) OfflineSkipOverlay(handle, "download:t") } } }
        rule.waitUntil(5_000) { has("online_skip") }
        assertEquals(2, SeekMarks.marks.value.size)
        shown.value = false
        rule.waitForIdle()
        assertNull("player closed: the offline times go", AnimeSync.skips.value)
        assertTrue(SeekMarks.marks.value.isEmpty())
    }

    @Test fun autoSkipWorksOffline() {
        OnlineSettings.setAutoSkip(ctx, true)
        AnimeSync.useOffline(OfflineSkips.keyOf("download:t"), listOf(intro))
        var pos = 70_000L
        val seeks = ArrayList<Long>()
        val handle = PlayerHandle(positionMs = { pos }, durationMs = { len }, seekTo = { seeks += it; pos = it })
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { OfflineSkipOverlay(handle, "download:t") } } }
        rule.waitUntil(5_000) { seeks.isNotEmpty() }
        assertEquals(150_000L, seeks.first())
    }

    @Test fun skipTimesOffInSettingsStayOffOffline() {
        OnlineSettings.setSkipIntro(ctx, false)
        AnimeSync.useOffline(OfflineSkips.keyOf("download:t"), listOf(intro))
        assertTrue(AnimeSync.skips.value!!.segments.isEmpty())
    }
}
