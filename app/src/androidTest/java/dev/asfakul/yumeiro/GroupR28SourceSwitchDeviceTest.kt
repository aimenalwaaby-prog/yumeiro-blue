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
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 3 on a real device, with a real extension over the real network. The title's own extension never answers
 * (loadLinks hangs). Internet Archive is *not* installed. Yumeiro must still play the film, found through Internet
 * Archive loaded for this search only (downloaded, safety-checked, loaded, never installed), and then show a popup with
 * its name, logo, safety check and Install; Install really installs it.
 *
 * The market list is pinned to Internet Archive (the full market would make the run depend on which of hundreds of
 * extensions are up today); the download, check, load, search and playback are all real. Log tag YuR28Switch.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28SourceSwitchDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val hang = HangDumpRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR28Switch", s)
    private val film = "The Little Shop of Horrors"
    private val tag = System.nanoTime().toString().takeLast(6)
    private var archive: RemoteExtension? = null
    private var hadArchive = false
    private var hubWasOn = true

    /** The own extension: has the film, and its links never come. */
    class Stuck(override var name: String, private val film: String) : MainAPI() {
        override var mainUrl = "https://stuck.invalid"
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(listOf(newMovieSearchResponse(film, "$mainUrl/film", TvType.Movie)), false)
        override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse(film, url, TvType.Movie, "$mainUrl/film/play")
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            delay(10 * 60_000L) // never answers
            return false
        }
    }

    private fun setProbeList(list: List<RemoteExtension>?) = runCatching {
        // Reflection so the same test runs on the code before item 3 (where MarketProbe does not exist yet).
        Class.forName("dev.asfakul.yumeiro.online.MarketProbe").getField("candidatesOverride").set(null, list)
    }.onFailure { log("market probe hook: $it") }.isSuccess

    @Before fun setUp() {
        runBlocking { ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx) }
        archive = runCatching { runBlocking { ExtensionSources.repoPlugins(ExtensionManager.DEFAULT_REPO).second }.first { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME } }
            .onFailure { log("repo: $it") }.getOrNull()
        assumeTrue("Internet Archive's repository is reachable", archive != null)
        val installed = ExtensionManager.state.value.installed.filter { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME }
        hadArchive = installed.isNotEmpty()
        runBlocking { installed.forEach { ExtensionManager.uninstall(ctx, it.key) } }
        OnlineRepository.clearCaches()
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.PARALLEL)
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value
        log("hook=${setProbeList(listOf(archive!!))} hadArchive=$hadArchive hubOn=$hubWasOn")
    }

    @After fun tearDown() {
        rule.runOnUiThread {
            runCatching { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() }
            OnlineSession.end(); dev.asfakul.yumeiro.player.PlaybackSession.releaseNow()
        }
        setProbeList(null)
        SourceHub.remove(BRIDGE)
        if (dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value != hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, hubWasOn)
        OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd))
        // Leave Internet Archive as it was before the test (it is a Yumix default on a fresh install).
        runBlocking {
            val now = ExtensionManager.state.value.installed.filter { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME }
            if (hadArchive && now.isEmpty()) archive?.let { runCatching { ExtensionManager.install(ctx, it, dev.asfakul.yumeiro.online.ExtensionReview.Mode.AUTO) } }
            if (!hadArchive) now.forEach { runCatching { ExtensionManager.uninstall(ctx, it.key) } }
        }
    }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()

    /** Plays the film from the stuck own extension; returns how long until a picture (or a failure). */
    private fun playStuck(): Long {
        FirstRun.toTabs(rule)
        val own = Stuck("YuSwitch Own $tag", film)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(own))
        OnlineRepository.clearCaches()
        PlaybackDiagnostics.reset("")
        val detail = runBlocking { OnlineRepository.load(own, "${own.mainUrl}/film", force = true) }
        val t0 = System.currentTimeMillis()
        rule.runOnUiThread { OnlineSession.play(ctx, detail) }
        runCatching {
            rule.waitUntil(150_000) {
                val s = OnlineSession.state.value
                (PlaybackDiagnostics.state.value.firstFrame && s?.phase == OnlineSession.Phase.PLAYING) || s?.phase == OnlineSession.Phase.FAILED
            }
        }
        return System.currentTimeMillis() - t0
    }

    /** Yumeiro's own (reserved) sources rescue a stuck extension first, when they are on; nothing is offered then. */
    @Test fun a_reservedSourcesRescueAStuckExtension() {
        if (!dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, true)
        val ms = playStuck()
        val s = OnlineSession.state.value
        log("RESERVED phase=${s?.phase} via=${s?.link?.via} firstFrame=${PlaybackDiagnostics.state.value.firstFrame} ms=$ms")
        FirstRun.shot("r28_switch_reserved")
        assertTrue("the film plays although its own extension never answered (phase=${s?.phase}, message=${s?.message})",
            PlaybackDiagnostics.state.value.firstFrame && s?.phase == OnlineSession.Phase.PLAYING)
        assertTrue("via another source, not the stuck one (via=${s?.link?.via})", s?.link?.via != null && s.link?.via?.startsWith("YuSwitch") != true)
        log("RESERVED_RESULT PASS ms=$ms via=${s?.link?.via}")
    }

    /** With Yumeiro's own sources off and nothing else installed that has it: an uninstalled extension is probed. */
    @Test fun b_stuckSourceSwitchesToAnUninstalledExtensionAndOffersIt() {
        dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        val t0 = System.currentTimeMillis() - playStuck()
        // Never waits forever: either a picture from somewhere else, or a clear failure.
        runCatching {
            rule.waitUntil(150_000) {
                val s = OnlineSession.state.value
                (PlaybackDiagnostics.state.value.firstFrame && s?.phase == OnlineSession.Phase.PLAYING) || s?.phase == OnlineSession.Phase.FAILED
            }
        }
        val ms = System.currentTimeMillis() - t0
        val s = OnlineSession.state.value
        log("SWITCH phase=${s?.phase} via=${s?.link?.via} url=${s?.link?.url} firstFrame=${PlaybackDiagnostics.state.value.firstFrame} ms=$ms message=${s?.message} links=${s?.links?.size}")
        FirstRun.shot("r28_switch_playing")
        assertTrue("the film plays although its own extension never answered (phase=${s?.phase}, message=${s?.message})",
            PlaybackDiagnostics.state.value.firstFrame && s?.phase == OnlineSession.Phase.PLAYING)
        assertTrue("it plays through Internet Archive, which is not installed (via=${s?.link?.via})", s?.link?.via == "Internet Archive")
        val popup = runCatching { rule.waitUntil(15_000) { has("ext_suggest") }; true }.getOrDefault(false)
        FirstRun.shot("r28_switch_offer")
        assertTrue("a popup offers the extension that found it", popup)
        assertTrue("with its name and safety check", has("ext_suggest_name") && has("ext_suggest_safety") && has("ext_suggest_install"))
        assertTrue("it was not installed by the search", ExtensionManager.state.value.installed.none { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME })
        FirstRun.clickTag(rule, "ext_suggest_install")
        val installed = runCatching {
            rule.waitUntil(90_000) { ExtensionManager.state.value.installed.any { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME } && !has("ext_suggest") }; true
        }.getOrDefault(false)
        FirstRun.shot("r28_switch_installed")
        log("SWITCH installed=$installed provider=${ExtensionManager.provider("Internet Archive") != null}")
        assertTrue("Install installs it", installed && ExtensionManager.provider("Internet Archive") != null)
        log("SWITCH_RESULT PASS ms=$ms")
    }

    companion object { const val BRIDGE = "yu-r28-switch" }
}
