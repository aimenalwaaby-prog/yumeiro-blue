/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import dev.asfakul.yumeiro.online.anticipation.AnticipationPrefs
import dev.asfakul.yumeiro.online.anticipation.Anticipator
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * R28 items 12 + 26: the title page starts finding sources for its Play button's episode as soon as it opens
 * (a slow extension: each loadLinks takes 5 s), and Play then starts from what was found — no second request to
 * the extension and no 5 s wait. Log tag YuR28Warm.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28TitleWarmDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val hang = HangDumpRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private val tag = System.nanoTime().toString().takeLast(6)
    private val title = "Yu Warm Show $tag"
    private fun log(s: String) = Log.i("YuR28Warm", s)

    class Slow(override var name: String, override var mainUrl: String, private val show: String) : MainAPI() {
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(listOf(newTvSeriesSearchResponse(show, "$mainUrl/slow/show", TvType.TvSeries)), false)
        override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items
        override suspend fun load(url: String): LoadResponse {
            app.get(url)
            return newTvSeriesLoadResponse(show, url, TvType.TvSeries, (1..3).map { n ->
                newEpisode("$mainUrl/slow/e$n.mp4", { name = "Ep $n"; episode = n; season = 1 }, false)
            })
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            app.get("$mainUrl/slow/links/${data.substringAfterLast('/')}")
            delay(5_000) // a slow provider
            callback(newExtractorLink(name, name, data) { referer = mainUrl; quality = Qualities.P720.value })
            return true
        }
    }

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                paths += p
                return if (p.endsWith(".mp4")) MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body(Buffer().write(clip)).build()
                else MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html><body>ok</body></html>").build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        AccessLadder.forgetLearned()
        OtherSources.init(ctx)
        AnticipationPrefs.init(ctx)
        AnticipationPrefs.setEnabled(ctx, true)
        Anticipator.clear()
    }

    @After fun tearDown() {
        rule.runOnUiThread {
            runCatching { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() }
            OnlineSession.end(); dev.asfakul.yumeiro.player.PlaybackSession.releaseNow()
        }
        SourceHub.remove(BRIDGE)
        runCatching { server.close() }
    }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun linkCalls() = synchronized(paths) { paths.count { it == "/slow/links/e1.mp4" } }

    @Test fun titlePageFindsSourcesSoPlayIsInstant() {
        FirstRun.toTabs(rule)
        val api = "YuWarm $tag"
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Slow(api, base, title)))
        OnlineRepository.clearCaches()
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult("$base/slow/show", api, title) }
        rule.waitUntil(60_000) { has("online_detail_play") || has("online_detail_error") || has("online_detail_missing") }
        FirstRun.shot("warm_details")
        assertTrue("the title page shows Play", has("online_detail_play"))
        // Nothing pressed yet: the page alone must have found the episode's sources.
        val ready = runCatching { rule.waitUntil(30_000) { Anticipator.isReady(api, "$base/slow/show", "", "$base/slow/e1.mp4") }; true }.getOrDefault(false)
        log("WARM ready=$ready calls=${linkCalls()}")
        assertTrue("sources for episode 1 were found while the title page was open (before Play)", ready)
        val before = linkCalls()
        PlaybackDiagnostics.reset("")
        // Times are taken from the session itself (a watcher off the main thread): when Play started this episode
        // and when a link was handed to the player. The tap helper's own waits (prompts, scrolling) are not counted.
        var playAt = 0L; var linkAt = 0L
        val t0 = System.currentTimeMillis()
        log("WARM state before Play: ${OnlineSession.state.value?.title}")
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            OnlineSession.state.collect { st ->
                val now = System.currentTimeMillis()
                if (st != null && playAt == 0L) playAt = now
                if (st?.link != null && linkAt == 0L) linkAt = now
            }
        }
        FirstRun.tapVisible(rule, "online_detail_play")
        // What item 12 changes is the wait for the extension: the time from the tap until a link is handed to the
        // player. Cold, that is the extension's 5 s. The first frame after it also includes creating the first
        // player of the process (CI run 46184811981: ~5 s on a software-GPU emulator, a YuStall in
        // YumeiroRenderersFactory), so it is logged, not judged.
        runCatching { rule.waitUntil(15_000) { OnlineSession.state.value?.link != null } }
        rule.waitUntil(60_000) { PlaybackDiagnostics.state.value.firstFrame || OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED }
        val ms = System.currentTimeMillis() - t0
        watch.cancel()
        val linkMs = if (playAt == 0L || linkAt == 0L) Long.MAX_VALUE else linkAt - playAt
        FirstRun.shot("warm_playing")
        log("WARM play linkMs=$linkMs tapToPlay=${if (playAt > 0) playAt - t0 else -1} firstFrameMs=$ms calls before=$before after=${linkCalls()} url=${OnlineSession.state.value?.link?.url}")
        assertTrue("episode 1 played", PlaybackDiagnostics.state.value.firstFrame)
        assertEquals("Play used the prepared links (no second request to the slow extension)", before, linkCalls())
        assertTrue("Play did not wait for the slow extension (link after $linkMs ms)", linkMs < 1_500)
        log("WARM_RESULT PASS linkMs=$linkMs firstFrameMs=$ms")
    }
    private companion object { const val BRIDGE = "yu-r28-title-warm" }
}
