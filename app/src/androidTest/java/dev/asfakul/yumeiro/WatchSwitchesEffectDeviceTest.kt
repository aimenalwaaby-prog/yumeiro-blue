/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 1, the watch page's own switches, in the real online player: Dim covers the page under the player and a tap
 * lifts it; Autoplay off opens the episode paused (on: it plays by itself); Auto-advance off stays on the finished
 * episode (on: the next one starts). The episodes come from a source like an installed extension, its video from a
 * local server with Range support. Log tag YuWatchFx; WATCHFX_RESULT lines are the evidence.
 */
@RunWith(AndroidJUnit4::class)
class WatchSwitchesEffectDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private var hadAutoPlay = true
    private var hadAutoNext = true
    private fun log(s: String) = Log.i("YuWatchFx", s)

    private class Show(base: String) : MainAPI() {
        override var name = "YuWatchFx"
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun load(url: String): LoadResponse = newTvSeriesLoadResponse("Yu Watch Switches", url, TvType.TvSeries, listOf(
            newEpisode("$mainUrl/v/1.mp4", { name = "First"; season = 1; episode = 1 }, false),
            newEpisode("$mainUrl/v/2.mp4", { name = "Second"; season = 1; episode = 2 }, false),
        ))
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            callback(newExtractorLink(name, name, data) { quality = Qualities.P720.value }); return true
        }
    }

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (!request.url.encodedPath.startsWith("/v/")) return MockResponse.Builder().code(404).build()
                val range = request.headers["Range"]?.removePrefix("bytes=")?.split("-")
                val from = range?.getOrNull(0)?.toLongOrNull() ?: 0L
                val to = range?.getOrNull(1)?.toLongOrNull()?.coerceAtMost(clip.size - 1L) ?: (clip.size - 1L)
                val b = MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                return if (range == null) b.code(200).body(Buffer().write(clip)).build()
                else b.code(206).addHeader("Content-Range", "bytes $from-$to/${clip.size}")
                    .body(Buffer().write(clip, from.toInt(), (to - from + 1).toInt())).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        WatchPrefs.init(ctx)
        hadAutoPlay = WatchPrefs.autoPlay.value; hadAutoNext = WatchPrefs.autoNext.value
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        WatchPrefs.setAutoPlay(ctx, hadAutoPlay); WatchPrefs.setAutoNext(ctx, hadAutoNext); WatchPrefs.setLightsOff(false)
        rule.runOnUiThread { runCatching { OnlineSession.end() }; PlaybackSession.releaseNow() }
        SourceHub.remove(BRIDGE)
        runCatching { server.close() }
    }

    private fun onMain(block: () -> Unit) = inst.runOnMainSync(block)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun playing(): Boolean { var p = false; onMain { p = PlaybackSession.playerForTest?.isPlaying == true }; return p }
    private fun ready(): Boolean { var r = false; onMain { r = PlaybackSession.playerForTest?.let { it.playbackState == androidx.media3.common.Player.STATE_READY } == true }; return r }
    private fun duration(): Long { var d = -1L; onMain { d = PlaybackSession.playerForTest?.duration ?: -1L }; return d }
    private fun index() = OnlineSession.state.value?.index ?: -1

    /** Opens episode 1 in the real player and waits until the player has it loaded (playing or not). */
    private fun open() {
        val api = Show(base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
        val detail = kotlinx.coroutines.runBlocking { OnlineRepository.load(api, "$base/title/yu", force = true) }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, episodeIndex = 0) }
        rule.waitUntil(90_000) { (ready() && duration() > 0) || OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED }
        assertTrue("the episode loaded: ${OnlineSession.state.value?.message}", ready() && duration() > 0)
    }

    @Test fun a_autoplayOffOpensPausedAndOnPlays() {
        WatchPrefs.setAutoPlay(ctx, false)
        open()
        SystemClock.sleep(3_000)
        val off = playing()
        FirstRun.shot("watchfx_autoplay_off")
        log("autoplay off: playing=$off")
        assertFalse("Autoplay off: the episode must not start by itself", off)
        // Close the player the way its X does (run 46229307906: releasing the engine directly left the old player
        // page on screen, so the replay never got a view), then wait until it is gone.
        rule.runOnUiThread {
            runCatching { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() }
            OnlineSession.end(); PlaybackSession.releaseNow()
        }
        runCatching { rule.waitUntil(10_000) { !has("video_player_root") } }
        SystemClock.sleep(1_000)
        WatchPrefs.setAutoPlay(ctx, true)
        PlaybackDiagnostics.reset("")
        open()
        val on = runCatching { rule.waitUntil(15_000) { playing() }; true }.getOrDefault(false)
        log("autoplay on: playing=$on")
        assertTrue("Autoplay on: the episode starts by itself", on)
        log("WATCHFX_RESULT autoplay PASS")
    }

    private fun toEnd() = onMain { PlaybackSession.playerForTest?.let { it.seekTo((it.duration - 800).coerceAtLeast(0)); it.play() } }

    @Test fun b_autoAdvanceOffStaysOnTheEpisode() {
        WatchPrefs.setAutoPlay(ctx, true)
        WatchPrefs.setAutoNext(ctx, false)
        open()
        assertEquals("starts on episode 1", 0, index())
        toEnd()
        SystemClock.sleep(9_000) // the countdown is 3 s; three times that and more
        FirstRun.shot("watchfx_autonext_off")
        log("auto-advance off: index=${index()}")
        assertEquals("Auto-advance off: stays on the finished episode", 0, index())
        WatchPrefs.setAutoNext(ctx, true)
        // The switch is read live: turning it on at the end starts the next episode.
        val moved = runCatching { rule.waitUntil(20_000) { index() == 1 }; true }.getOrDefault(false)
        log("auto-advance on: index=${index()}")
        FirstRun.shot("watchfx_autonext_on")
        assertTrue("Auto-advance on: the next episode starts", moved)
        log("WATCHFX_RESULT autoadvance PASS")
    }

    @Test fun c_dimCoversThePageAndATapLiftsIt() {
        WatchPrefs.setAutoPlay(ctx, true)
        open()
        // r31 §10: Dim lives in the three-dot menu at the end of the tabs under the player.
        val bar = runCatching { rule.waitUntil(15_000) { has("online_watch_more") }; true }.getOrDefault(false)
        assumeTrue("the watch page with its More menu is on screen (docked layout)", bar)
        assertFalse("not dimmed at first", has("watch_lights_overlay"))
        rule.onNodeWithTag("online_watch_more", true).performClick()
        rule.waitUntil(5_000) { has("watch_light") }
        rule.onNodeWithTag("watch_light", true).performClick()
        val dim = runCatching { rule.waitUntil(5_000) { has("watch_lights_overlay") }; true }.getOrDefault(false)
        FirstRun.shot("watchfx_dim_on")
        assertTrue("Dim covers the page", dim && WatchPrefs.lightsOff.value)
        assertTrue("the player keeps playing under Dim", playing())
        rule.onNodeWithTag("watch_lights_overlay", true).performClick()
        val lifted = runCatching { rule.waitUntil(5_000) { !has("watch_lights_overlay") }; true }.getOrDefault(false)
        FirstRun.shot("watchfx_dim_off")
        assertTrue("a tap lifts Dim", lifted && !WatchPrefs.lightsOff.value)
        log("WATCHFX_RESULT dim PASS")
    }

    companion object { const val BRIDGE = "yu-watchfx" }
}
