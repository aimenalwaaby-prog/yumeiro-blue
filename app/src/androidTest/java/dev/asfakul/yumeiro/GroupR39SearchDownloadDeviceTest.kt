/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.components.TabSearch
import dev.asfakul.yumeiro.ui.screens.online.YumixPick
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
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.atomic.AtomicInteger

/**
 * r39 items 33 and 34 in the real app on a phone / TV emulator.
 *  a item 33: on one extension's page, its search finds a title that is not on its loaded home (the extension's own
 *    search) and never shows another extension's result; Enter does not leave for the all-sources search.
 *  b item 34: an episode download whose first link answers 403 (a stale link, as AnimePahe's do) asks the extension
 *    for a fresh link once and finishes.
 * Log tag YuR39SD; a line "R39SD_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39SearchDownloadDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR39SD", s)
    private val bridge = "yu_r39_sd_bridge"
    private val stamp = System.currentTimeMillis() % 100_000
    private var server: MockWebServer? = null
    private val started = ArrayList<String>()

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 600) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    /** Home has ten titles; search answers [hit] for any query with "gem". */
    private class Shelf(override var name: String, private val hit: String) : MainAPI() {
        override var mainUrl = "https://yu-r39-sd-${name.hashCode()}.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$mainUrl/home" to "Home")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, (1..10).map { i -> newMovieSearchResponse("$name home title $i", "$mainUrl/t/$i", TvType.Movie) }, false)
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(if ("gem" in query.lowercase()) listOf(newMovieSearchResponse(hit, "$mainUrl/hit", TvType.Movie)) else emptyList(), false)
        override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items
        override suspend fun load(url: String): LoadResponse = newTvSeriesLoadResponse(name, url, TvType.TvSeries, emptyList())
    }

    /** One episode; the first link asked for is stale (403), the next one works. */
    private class Stale(override var name: String, private val base: String, private val asked: AtomicInteger) : MainAPI() {
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun search(query: String): List<SearchResponse> = listOf(newTvSeriesSearchResponse("Yu R39 Stale Show", "$base/show", TvType.TvSeries))
        override suspend fun load(url: String): LoadResponse =
            newTvSeriesLoadResponse("Yu R39 Stale Show", url, TvType.TvSeries, listOf(newEpisode("$base/ep1", { name = "Ep 1"; episode = 1; season = 1 }, false)))
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            val n = asked.incrementAndGet()
            val path = if (n == 1) "dead" else "live"
            callback(newExtractorLink(name, name, "$base/$path/e1.mp4") { referer = base; quality = Qualities.P720.value })
            return true
        }
    }

    @After fun tearDown() {
        runCatching { inst.runOnMainSync { TabSearch.close(TabSearch.YUMIX_PICK) } }
        runCatching { YumixPick.selected.value = null }
        started.forEach { runCatching { OnlineDownloads.delete(ctx, it) } }
        runCatching { SourceHub.remove(bridge) }
        runCatching { server?.close() }
    }

    @Test fun a_item33_extensionSearchStaysOnThatExtension() {
        val own = Shelf("YuR39 Own $stamp", "Yu R39 Hidden Gem Own")
        val other = Shelf("YuR39 Other $stamp", "Yu R39 Hidden Gem Other")
        SourceHub.publishVideo(bridge, SourceHub.Ecosystem.CLOUDSTREAM, listOf(own, other))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        wait("both extensions published") { ExtensionManager.provider(own.name) != null && ExtensionManager.provider(other.name) != null }
        FirstRun.tapVisible(rule, "nav_tab_yumix"); settle()
        if (!has("online_filter")) runCatching { FirstRun.tapVisible(rule, "quick_card_hues") }
        wait("Show videos from", 120_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("extension list") { has("online_filter_${own.name}") }
        rule.onAllNodesWithTag("online_filter_${own.name}", true)[0].performClick(); settle()
        wait("its page with the home loaded", 90_000) { has("hue_page") && hasText("${own.name} home title 1") }
        assertFalse("the hidden title is not on the home", hasText("Yu R39 Hidden Gem Own"))
        rule.runOnUiThread { TabSearch.toggle(TabSearch.YUMIX_PICK) }
        wait("search field") { has("hue_section_search") }
        rule.onAllNodesWithTag("hue_section_search", true).onFirst().performTextInput("hidden gem")
        val direct = runBlocking { OnlineRepository.searchPage(ExtensionManager.provider(own.name)!!, "hidden gem", 1) }.map { it.name to it.api }
        log("a direct search of ${own.name}: $direct")
        fun countText() = runCatching { rule.onAllNodesWithTag("hue_section_search_count", true).onFirst().fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() }.getOrNull()
        // The page waits 450 ms after the last key before asking the extension; the compose test clock only moves
        // when told, so move it past the pause (and again while the answer arrives).
        val found = runCatching { wait("the extension's own search found it", 30_000) {
            rule.mainClock.advanceTimeBy(500); hasText("Yu R39 Hidden Gem Own") } }
        log("a count='${countText()}' field='${runCatching { rule.onAllNodesWithTag("hue_section_search", true).onFirst().fetchSemanticsNode().config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText) }.getOrNull()}'")
        if (found.isFailure) FirstRun.shot("r39_sd_a_not_found")
        found.getOrThrow()
        assertFalse("another extension's result shown", hasText("Yu R39 Hidden Gem Other"))
        assertTrue("the count names the extension", hasText("on ${own.name}"))
        FirstRun.shot("r39_sd_a_search")
        // Enter (the keyboard's search) stays on this page.
        FirstRun.shell("input keyevent 66"); settle(1_500)
        assertTrue("still on the extension's page", has("hue_page") && YumixPick.selected.value == own.name)
        assertFalse("did not jump to the all-sources search", has("online_search_screen"))
        log("R39SD_RESULT_A PASS")
    }

    @Test fun b_item34_staleLinkGetsAFreshOneAndFinishes() {
        val clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        val hits = ArrayList<String>()
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                synchronized(hits) { hits += p }
                return when {
                    p.startsWith("/dead/") -> MockResponse.Builder().code(403).body("Forbidden").build()
                    p.startsWith("/live/") -> MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body(Buffer().write(clip)).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        s.start(); server = s
        val base = "http://${s.hostName}:${s.port}"
        val asked = AtomicInteger()
        val api = Stale("YuR39 Stale $stamp", base, asked)
        SourceHub.publishVideo(bridge, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        wait("extension published") { ExtensionManager.provider(api.name) != null }
        val detail = runBlocking { OnlineRepository.load(api, "$base/show", force = true) }
        val ep = detail.episodes.values.first().first()
        OnlineDownloads.ensureLoaded(ctx)
        assertEquals(1, OnlineDownloads.enqueueEpisodes(ctx, detail, detail.episodes.keys.first(), listOf(0 to ep)))
        val id = OnlineDownloads.items.value.first { it.api == api.name }.id
        started += id
        wait("download finished or failed", 120_000) { OnlineDownloads.get(id)?.status.let { it == Status.DONE || it == Status.FAILED } }
        val item = OnlineDownloads.get(id)
        log("b status=${item?.status} error='${item?.error}' asked=${asked.get()} hits=${synchronized(hits) { hits.toList() }}")
        assertEquals("error='${item?.error}'", Status.DONE, item?.status)
        assertTrue("the stale link was tried first", synchronized(hits) { hits.any { it.startsWith("/dead/") } })
        assertEquals("a fresh link was asked for once", 2, asked.get())
        val file = item?.let { OnlineDownloads.fileOf(ctx, it) }
        assertTrue("file saved", file != null && file.exists() && file.length() == clip.size.toLong())
        log("R39SD_RESULT_B PASS")
    }
}
