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
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.atomic.AtomicInteger

/**
 * Issue #79 item 45 on a real phone / TV emulator, with the network on: a downloaded episode plays its saved file at
 * once instead of searching the sources ("starts finding sources"). A local server is the extension's site; its
 * `loadLinks` is counted, so a search shows up.
 *  a downloaded episode 1: first frame from the saved file (file://, "Downloaded"), loadLinks never called, the clock moves.
 *  b next episode (also downloaded): the same.
 *  c the saved file was removed from the phone: the sources are searched and the episode still plays.
 * Log tag YuR40Play; a line "R40P_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR40Issue79PlayDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR40Play", s)
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private lateinit var clip: ByteArray
    private val searches = AtomicInteger(0)

    private inner class Series(url: String) : MainAPI() {
        override var name = API
        override var mainUrl = url
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun load(url: String): LoadResponse = newTvSeriesLoadResponse("Yu R40 Show", url, TvType.TvSeries,
            (1..3).map { n -> newEpisode("yur40ep$n", { name = "Episode $n"; episode = n }, false) })
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            searches.incrementAndGet()
            log("loadLinks($data)")
            callback(newExtractorLink(name, name, "$mainUrl/media/$data.mp4") { quality = Qualities.P720.value })
            return true
        }
    }

    @Before fun setUp() {
        clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Content-Length", clip.size.toString()).body(Buffer().write(clip)).build()
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
        searches.set(0)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() } }
        runCatching { OnlineDownloads.items.value.filter { it.api == API }.forEach { OnlineDownloads.fileOf(ctx, it).delete() } }
        runCatching { OnlineDownloads.setItemsForTest(ctx, OnlineDownloads.items.value.filter { it.api != API }) }
        runCatching { SourceHub.remove(BRIDGE) }
        runCatching { server.close() }
    }

    private fun position(): Long { var p = -1L; rule.runOnUiThread { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }

    /** The series loaded through the real repository, with episodes 1 and 2 downloaded (real files of a real clip). */
    private fun seriesWithDownloads(): OnlineDetail {
        val api = Series(base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        val d = runBlocking { OnlineRepository.load(api, "$base/show/r40") }
        val eps = d.episodes.values.first()
        assertEquals("three episodes", 3, eps.size)
        OnlineDownloads.ensureLoaded(ctx)
        val items = eps.take(2).mapIndexed { i, e ->
            OnlineDownloads.Item(
                id = "yu_r40_${i + 1}", title = d.name, api = d.api, titleUrl = d.url, episodeLabel = "Episode ${i + 1}",
                posterUrl = null, posterHeaders = emptyMap(), url = "", isHls = false, headers = emptyMap(),
                fileName = "Yu R40 Show E${i + 1}.mp4", status = OnlineDownloads.Status.DONE, bytes = clip.size.toLong(), total = clip.size.toLong(),
                kind = OnlineDownloads.Kind.EPISODE, folder = "Yu R40 Show", data = e.data, order = i, finishedAt = System.currentTimeMillis(),
            )
        }
        OnlineDownloads.setItemsForTest(ctx, OnlineDownloads.items.value.filter { it.api != API } + items)
        items.forEach { OnlineDownloads.fileOf(ctx, it).writeBytes(clip) }
        assertTrue("downloads seeded", items.all { OnlineDownloads.savedEpisode(d.api, d.url, it.data) != null })
        return d
    }

    private fun waitPlaying(what: String, index: Int, ms: Long = 60_000) {
        val ok = runCatching {
            rule.waitUntil(ms) {
                val s = OnlineSession.state.value
                s?.index == index && s.phase == OnlineSession.Phase.PLAYING && PlaybackDiagnostics.state.value.firstFrame && position() > 1_500
            }; true
        }.getOrDefault(false)
        val s = OnlineSession.state.value
        log("$what index=${s?.index} phase=${s?.phase} via=${s?.link?.via} url=${s?.link?.url?.take(90)} links=${s?.links?.size} searches=${searches.get()} pos=${position()} diag=${PlaybackDiagnostics.state.value}")
        if (!ok) FirstRun.shot("r40p_${what.replace(' ', '_')}")
        assertTrue("$what: plays (index=${s?.index} phase=${s?.phase} message=${s?.message} pos=${position()})", ok)
    }

    @Test fun a_downloadedEpisodePlaysItsFileWithoutSearching() {
        val d = seriesWithDownloads()
        rule.runOnUiThread { OnlineSession.play(ctx, d, episodeIndex = 0, resumeMs = 0L) }
        waitPlaying("episode 1", 0)
        val s = OnlineSession.state.value!!
        assertEquals("from the saved file", OnlineSession.SAVED_VIA, s.link?.via)
        assertTrue("a file on this phone: ${s.link?.url}", s.link?.url?.startsWith("file:") == true)
        assertEquals("no source search", 0, searches.get())
        assertEquals("one link (no list of sources)", 1, s.links.size)
        FirstRun.shot("r40p_a_plays_download")
        log("R40P_RESULT_A PASS")
    }

    @Test fun b_nextDownloadedEpisodeAlsoPlaysItsFile() {
        val d = seriesWithDownloads()
        rule.runOnUiThread { OnlineSession.play(ctx, d, episodeIndex = 0, resumeMs = 0L) }
        waitPlaying("episode 1", 0)
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread { OnlineSession.next(ctx) }
        waitPlaying("episode 2", 1)
        assertEquals("from the saved file", OnlineSession.SAVED_VIA, OnlineSession.state.value?.link?.via)
        assertEquals("no source search", 0, searches.get())
        log("R40P_RESULT_B PASS")
    }

    @Test fun c_removedFileFallsBackToTheSources() {
        val d = seriesWithDownloads()
        OnlineDownloads.items.value.filter { it.api == API && it.order == 0 }.forEach { OnlineDownloads.fileOf(ctx, it).delete() }
        rule.runOnUiThread { OnlineSession.play(ctx, d, episodeIndex = 0, resumeMs = 0L) }
        waitPlaying("episode 1 from the sources", 0)
        assertTrue("sources searched", searches.get() > 0)
        assertTrue("an online link", OnlineSession.state.value?.link?.via != OnlineSession.SAVED_VIA)
        log("R40P_RESULT_C PASS")
    }

    companion object {
        const val API = "Yu R40 Series"
        const val BRIDGE = "yu-r40-play"
    }
}
