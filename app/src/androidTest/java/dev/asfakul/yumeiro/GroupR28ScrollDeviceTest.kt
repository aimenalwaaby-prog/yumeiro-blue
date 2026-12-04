/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.YumixDefaults
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import dev.asfakul.yumeiro.stream.StreamRequest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 11: Home and Yumix keep their exact scroll position after a stream is opened and closed (no jump to the
 * top, no reload). The list is scrolled down, a local clip plays in the app's player, the player is closed with
 * Back, and the list's scroll position is read again. Log tag YuR28Scroll: GR28_SCROLL_RESULT PASS. Shots gr28scroll_*.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28ScrollDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR28Scroll", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 30_000): Boolean = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private val hub = GroupOFakeHub()
    private lateinit var media: MockWebServer

    /** A local extension whose front page is long (many shelves), so Yumix scrolls. */
    private class LongFeed(override var name: String) : MainAPI() {
        override var mainUrl = "https://${name.lowercase().replace(' ', '-')}.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf(*(1..12).map { "$mainUrl/s$it" to "Shelf $it" }.toTypedArray())
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(HomePageList(request.name, (1..10).map { newMovieSearchResponse("${request.name} title $it", "${request.data}/$it", TvType.Movie) }), false)
        override suspend fun search(query: String, page: Int): SearchResponseList = newSearchResponseList(emptyList(), false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("$name title", url, TvType.Movie, url)
    }

    @Before fun setUp() {
        val clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        media = MockWebServer()
        media.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Content-Length", clip.size.toString()).body(Buffer().write(clip)).build()
        }
        media.start()
        hub.start()
        HubDiscover.baseForTest = hub.base
        HubDiscover.clearCache()
        dev.asfakul.yumeiro.ui.screens.online.Discover.memory.clear()
        dev.asfakul.yumeiro.ui.screens.online.Discover.providerMemory.clear()
        dev.asfakul.yumeiro.ui.components.ScrollMemory.clear()
        YumixDefaults.resetForTest()
        inst.runOnMainSync { YumixDefaults.init(ctx); YumixDefaults.setPicked(ctx, null) }
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(LongFeed(EXT)))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        SourceHub.remove(BRIDGE); HubDiscover.baseForTest = null; HubDiscover.clearCache(); hub.close()
        runCatching { media.close() }
    }

    /** The list's scroll position (px) as the list reports it to accessibility. */
    private fun position(tag: String): Float? = runCatching {
        rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()
    }.getOrNull()

    private fun openAndCloseStream(name: String) {
        PlaybackDiagnosticsReset()
        val url = media.url("/clip/$name.mp4").toString()
        rule.runOnUiThread { dev.asfakul.yumeiro.stream.IncomingMedia.open(ctx, StreamRequest(url = url, title = "Scroll clip $name")) }
        val played = runCatching { rule.waitUntil(30_000) { dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value.firstFrame }; true }.getOrDefault(false)
        FirstRun.shot("gr28scroll_${name}_playing")
        log("GR28_SCROLL $name played=$played")
        // Close the player the way a user does: Back (full screen → watch page → closed).
        // Run 46179971982: a fixed 900 ms between presses counted a closing player as still open, and the third Back
        // left the app. Each Back now waits for the player to go before the next one.
        // Run 46181173901: one Back docks the player as the floating mini window (still tagged video_player_root), so
        // a second Back was a page Back and moved Videos → Home. One Back, then the mini window's close (X).
        // Run 46220677305 (tv-api34): a remote's Back steps (controls → full screen → leave), so one Back left the player
        // on screen over Home, and releasing the player did not close its page ("Yumix did not open"). On TV, Back
        // until it is gone (at most 3); on a phone one Back, then the mini window is closed.
        // Run 46229309691 (tv-api34): the third Back went past the floating player to the page and left Yumix. Back
        // only while the player is full (not yet the floating window); the floating window is then closed by its X.
        val backs = if (dev.asfakul.yumeiro.Edition.isTv) 3 else 1
        repeat(backs) {
            if (!has("video_player_root") || has("video_floating_player")) return@repeat
            FirstRun.shell("input keyevent 4")
            runCatching { rule.waitUntil(4_000) { !has("video_player_root") } }
            rule.waitForIdle()
        }
        if (has("video_player_root")) {
            log("GR28_SCROLL $name player docked; closing it")
            rule.runOnUiThread {
                runCatching { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() }
                PlaybackSession.releaseNow()
            }
            runCatching { rule.waitUntil(5_000) { !has("video_player_root") } }
        }
        rule.waitForIdle()
    }

    private fun PlaybackDiagnosticsReset() = dev.asfakul.yumeiro.player.PlaybackDiagnostics.reset("")

    private fun check(listTag: String, name: String): String? {
        assertTrue("$listTag is there · ${FirstRun.onScreen(rule).take(300)}", waitTag(listTag, 60_000))
        SystemClock.sleep(2_500); rule.waitForIdle()
        val listNode = rule.onAllNodesWithTag(listTag, true).fetchSemanticsNodes().first()
        val count = rule.runOnUiThread { listNode.config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount ?: -1 }
        val target = if (count > 0) (count - 1).coerceAtMost(6) else 6
        runCatching { rule.onAllNodesWithTag(listTag, true).onFirst().performScrollToIndex(target) }
        SystemClock.sleep(800); rule.waitForIdle()
        val before = position(listTag)
        FirstRun.shot("gr28scroll_${name}_before")
        openAndCloseStream(name)
        val back = waitTag(listTag, 20_000)
        SystemClock.sleep(2_500); rule.waitForIdle()
        val after = position(listTag)
        FirstRun.shot("gr28scroll_${name}_after")
        log("GR28_SCROLL $name list=$listTag items=$count target=$target before=$before after=$after back=$back")
        if (before == null || before < 50f) return "$name: the list did not scroll (before=$before items=$count)"
        if (after == null || kotlin.math.abs(after - before) > maxOf(24f, before * 0.03f)) return "$name: position $before → $after after the stream"
        return null
    }

    @Test fun homeAndYumixKeepTheirScrollAfterAStream() {
        val problems = mutableListOf<String>()
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        check("home_list", "home")?.let { problems += it }
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        assertTrue("Yumix did not open · ${FirstRun.onScreen(rule)}", waitTag("online_filter", 120_000))
        runCatching { rule.waitUntil(60_000) { has("online_home_list") } }
        check("online_home_list", "yumix")?.let { problems += it }
        log("GR28_SCROLL problems=$problems")
        assertTrue("scroll lost: $problems", problems.isEmpty())
        log("GR28_SCROLL_RESULT PASS")
    }

    /** Left edge (dp) of every section heading and extension header inside [listTag], relative to the list. */
    private fun edges(listTag: String): List<Pair<String, Float>> {
        val d = rule.activity.resources.displayMetrics.density
        val list = rule.onAllNodesWithTag(listTag, true).fetchSemanticsNodes().firstOrNull() ?: return emptyList()
        val inList = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(listTag))
        val heads = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and inList, true).fetchSemanticsNodes() +
            rule.onAllNodes(androidx.compose.ui.test.hasTestTag("online_group_header") and inList, true).fetchSemanticsNodes()
        return rule.runOnUiThread { heads.filter { it.boundsInRoot.width > 1f && it.boundsInRoot.top >= list.boundsInRoot.top && it.boundsInRoot.bottom <= list.boundsInRoot.bottom }
            .map { n ->
                val text = (listOf(n) + n.children).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.joinToString(" ").take(28)
                text.ifBlank { n.config.getOrNull(SemanticsProperties.TestTag) ?: "?" } to (n.boundsInRoot.left - list.boundsInRoot.left) / d
            } }
    }

    /** [edges] while the list is scrolled through its first rows, so every section on the way is measured once. */
    private fun allEdges(listTag: String): List<Pair<String, Float>> {
        val ln = rule.onAllNodesWithTag(listTag, true).fetchSemanticsNodes().firstOrNull()
        val rows = rule.runOnUiThread { ln?.config?.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount ?: 1 }
        val seen = LinkedHashMap<String, Float>()
        for (i in listOf(0, 3, 6, 9, 12).map { it.coerceAtMost((rows - 1).coerceAtLeast(0)) }.distinct()) {
            runCatching { rule.onAllNodesWithTag(listTag, true).onFirst().performScrollToIndex(i) }
            SystemClock.sleep(700); rule.waitForIdle()
            edges(listTag).forEach { (k, v) -> seen.putIfAbsent(k, v) }
        }
        runCatching { rule.onAllNodesWithTag(listTag, true).onFirst().performScrollToIndex(0) }
        return seen.toList()
    }

    /**
     * R28 item 21: Home and Yumix use one spacing rhythm, so every section heading starts at the same side gutter
     * on both screens (no section indented more or less than the others). Log GR28_GUTTER_RESULT PASS.
     */
    @Test fun homeAndYumixShareOneGutter() {
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        assertTrue("home_list is there", waitTag("home_list", 60_000))
        SystemClock.sleep(3_000); rule.waitForIdle()
        val home = allEdges("home_list")
        FirstRun.shot("gr28gutter_home")
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        assertTrue("Yumix did not open · ${FirstRun.onScreen(rule)}", waitTag("online_filter", 120_000))
        runCatching { rule.waitUntil(60_000) { has("online_home_list") } }
        SystemClock.sleep(3_000); rule.waitForIdle()
        val yumix = allEdges("online_home_list")
        FirstRun.shot("gr28gutter_yumix")
        log("GR28_GUTTER home=$home yumix=$yumix")
        assertTrue("fewer than 3 section headings measured on Home: $home", home.size >= 3)
        assertTrue("fewer than 2 section headings measured on Yumix: $yumix", yumix.size >= 2)
        val gutter = dev.asfakul.yumeiro.ui.components.YuSpacing.Gutter.value
        val off = (home + yumix).filter { kotlin.math.abs(it.second - gutter) > 1.5f }
        assertTrue("headings off the ${gutter}dp gutter: $off", off.isEmpty())
        log("GR28_GUTTER_RESULT PASS")
    }

    companion object {
        const val BRIDGE = "yu-r28-scroll"
        const val EXT = "YuScroll Long"
    }
}
