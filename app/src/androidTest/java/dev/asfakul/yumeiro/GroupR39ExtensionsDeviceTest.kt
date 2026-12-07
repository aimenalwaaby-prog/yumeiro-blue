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
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.AccessLadder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionScanner
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.profiles.ProfileScope
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.screens.online.YumixPick
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Request
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r39 re-verification of r37 items 9, 10, 24, 25 and 26 on a real phone / TV emulator.
 *  a item 24: a title opened from one extension picked in "Show videos from" whose own extension has nothing:
 *    the player says so (fallback card), Continue plays another extension's source.
 *  b item 24: the own extension has sources: only its sources are listed and played; once it is done
 *    "Show similar sources" adds the other extensions' sources.
 *  c item 25: an update popup offers "Never show again"; after it, that extension's update is not asked again
 *    (background / bulk), while its own Update button still asks.
 *  d items 10, 26, 9: the real Internet Archive extension installed three times from three repositories (no cap);
 *    "Show videos from" shows the name once and it opens to every copy, each with where it came from; a second
 *    profile sees the same extensions.
 * Log tag YuR39Ext; a line "R39EXT_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39ExtensionsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private var server: MockWebServer? = null
    private lateinit var base: String
    private val tag = System.nanoTime().toString().takeLast(6)
    private val title = "Yu R39 Show $tag"
    private val installedKeys = mutableListOf<String>()
    private val addedProfiles = mutableListOf<String>()
    private var iaBytes = ByteArray(0)

    private fun log(s: String) = Log.i("YuR39Ext", s)
    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun tagsWith(part: String): List<String> = runCatching {
        rule.onAllNodes(SemanticsMatcher("tag has $part") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.contains(part) == true }, true)
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    }.getOrDefault(emptyList())
    private fun click(t: String) { wait("tag $t") { has(t) }; rule.onAllNodesWithTag(t, true)[0].performClick(); settle() }

    open class Site(override var name: String, override var mainUrl: String, private val show: String, private val file: String, private val has: Boolean) : MainAPI() {
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun search(query: String, page: Int): SearchResponseList {
            app.get("$mainUrl/$file/search?q=$query")
            return newSearchResponseList(listOf(newTvSeriesSearchResponse(show, "$mainUrl/$file/show", TvType.TvSeries)), false)
        }
        override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items
        override suspend fun load(url: String): LoadResponse {
            app.get(url)
            return newTvSeriesLoadResponse(show, url, TvType.TvSeries, (1..2).map { n ->
                newEpisode("$mainUrl/$file/e$n.mp4", { name = "Ep $n"; episode = n; season = 1 }, false)
            })
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            app.get("$mainUrl/$file/links/${data.substringAfterLast('/')}")
            if (has) callback(newExtractorLink(name, name, data) { referer = mainUrl; quality = Qualities.P720.value })
            return true
        }
    }

    private fun startServer() {
        val clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        val s = MockWebServer()
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                return when {
                    p.endsWith(".cs3") && iaBytes.isNotEmpty() -> MockResponse.Builder().body(Buffer().write(iaBytes)).build()
                    p.endsWith(".mp4") -> MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body(Buffer().write(clip)).build()
                    else -> MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html><body>ok</body></html>").build()
                }
            }
        }
        s.start()
        server = s
        base = "http://${s.hostName}:${s.port}"
    }

    @After fun tearDown() {
        runCatching { close() }
        runCatching { YumixPick.selected.value = null }
        runCatching { SourceHub.remove(BRIDGE) }
        runCatching { OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd)) }
        runBlocking { installedKeys.forEach { k -> runCatching { ExtensionManager.uninstall(ctx, k) } } }
        runCatching { Profiles.select(ctx, Profiles.DEFAULT) }
        addedProfiles.forEach { runCatching { Profiles.remove(ctx, it) } }
        runCatching { rule.runOnUiThread { ProfileSession.chosen.value = true } }
        runCatching { server?.close() }
    }

    private fun close() {
        rule.runOnUiThread {
            androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer()
            OnlineSession.end(); dev.asfakul.yumeiro.player.PlaybackSession.releaseNow()
        }
        runCatching { rule.waitUntil(10_000) { OnlineSession.state.value == null } }
        rule.waitForIdle()
    }

    private fun waitFrame(ms: Long = 90_000): Boolean = runCatching {
        rule.waitUntil(ms) {
            val s = OnlineSession.state.value
            (PlaybackDiagnostics.state.value.firstFrame && s?.phase == OnlineSession.Phase.PLAYING) || s?.phase == OnlineSession.Phase.FAILED
        }
        PlaybackDiagnostics.state.value.firstFrame && OnlineSession.state.value?.phase == OnlineSession.Phase.PLAYING
    }.getOrDefault(false)

    /** Publishes "own" (with or without links) and "other" (with links), picks "own" in Show videos from, plays episode 1. */
    private fun playFocused(ownHas: Boolean): Pair<MainAPI, MainAPI> {
        startServer()
        AccessLadder.forgetLearned()
        OtherSources.init(ctx)
        OtherSources.setMode(ctx, OtherSources.Mode.PARALLEL)
        val own = Site("YuR39 Own $tag", base, title, "own", ownHas)
        val other = Site("YuR39 Other $tag", base, title, "other", true)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(own, other))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
        wait("both sources published") { ExtensionManager.provider(own.name) != null && ExtensionManager.provider(other.name) != null }
        YumixPick.selected.value = own.name
        PlaybackDiagnostics.reset("")
        val detail = runBlocking { OnlineRepository.load(own, "$base/own/show", force = true) }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, version = "", episodeIndex = 0, resumeMs = 0L) }
        return own to other
    }

    @Test fun a_item24_pickedExtensionWithNothingFallsBackToAnother() {
        val (_, other) = playFocused(ownHas = false)
        wait("fallback card", 90_000) { has("extension_fallback") }
        val s = OnlineSession.state.value
        log("a fallback=${s?.fallback} focused=${s?.focused} held=${s?.held?.size} links=${s?.links?.size} firstFrame=${PlaybackDiagnostics.state.value.firstFrame}")
        assertTrue("focused on the picked extension", s?.focused == true)
        assertTrue("fallback state", s?.fallback == true)
        assertFalse("nothing from another extension started by itself", PlaybackDiagnostics.state.value.firstFrame)
        FirstRun.shot("r39_ext_a_fallback")
        click("extension_fallback_continue")
        assertTrue("the other extension's source played", waitFrame())
        assertEquals(other.name, OnlineSession.state.value?.link?.via)
        wait("card closed once playing") { !has("extension_fallback") }
        log("R39EXT_RESULT_A PASS")
    }

    @Test fun b_item24_ownSourcesFirstThenShowSimilar() {
        val (own, other) = playFocused(ownHas = true)
        assertTrue("own source played", waitFrame())
        val s0 = OnlineSession.state.value
        assertEquals("plays its own extension's source", null, s0?.link?.via)
        assertTrue("own link url", s0?.link?.url?.contains("/own/") == true)
        wait("Show similar sources offered", 60_000) { OnlineSession.state.value?.canShowSimilar == true }
        val s1 = OnlineSession.state.value!!
        log("b links=${s1.links.map { it.via }} held=${s1.held.map { it.via }}")
        assertTrue("only own sources are listed", s1.links.all { it.via == null })
        assertTrue("other extension waits in held", s1.held.any { it.via == other.name })
        // The real button in the Sources panel.
        if (!has("online_player_sources")) { runCatching { rule.onAllNodesWithTag("online_player_bar", true) }; inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DPAD_CENTER); settle() }
        var viaUi = false
        if (has("online_player_sources")) {
            click("online_player_sources")
            runCatching { rule.waitUntil(10_000) { has("sources_show_similar") } }
            if (has("sources_show_similar")) { FirstRun.shot("r39_ext_b_show_similar"); click("sources_show_similar"); viaUi = true }
        }
        if (!viaUi) rule.runOnUiThread { OnlineSession.showSimilar() }
        wait("other sources listed") { OnlineSession.state.value?.links?.any { it.via == other.name } == true }
        val s2 = OnlineSession.state.value!!
        assertEquals("own source stays first", null, s2.links.first().via)
        assertEquals("still playing own", null, s2.link?.via)
        log("b own=${own.name} viaUi=$viaUi after=${s2.links.map { it.via }}")
        log("R39EXT_RESULT_B PASS viaUi=$viaUi")
    }

    @Test fun c_item25_neverShowAgainForOneExtensionsUpdate() {
        FirstRun.toTabs(rule)
        ExtensionReview.attach(ctx)
        wait("review host on screen") { ExtensionReview.hostAttached }
        val key = "yu_r39_ext_$tag"
        val report = ExtensionScanner.Report(ExtensionScanner.Level.DANGER, listOf(ExtensionScanner.Finding(ExtensionScanner.Level.DANGER, "Reads files", "test")))
        val io = CoroutineScope(Dispatchers.IO)
        fun ask(mode: ExtensionReview.Mode) = io.async { ExtensionReview.decide(mode, "Yu R39 Ext", 7, "Yu repo", true, report, key) }
        // "Not now" only closes it: the next update check asks again.
        val first = ask(ExtensionReview.Mode.IF_RISKY)
        wait("update popup") { has("extension_review") && has("extension_review_never") }
        FirstRun.shot("r39_ext_c_popup")
        click("extension_review_cancel")
        assertFalse(runBlocking { first.await() })
        assertFalse(ExtensionReview.updateMuted(key))
        val second = ask(ExtensionReview.Mode.IF_RISKY)
        wait("asked again after Not now") { has("extension_review_never") }
        click("extension_review_never")
        assertFalse(runBlocking { second.await() })
        assertTrue("muted after Never show again", ExtensionReview.updateMuted(key))
        assertTrue("saved", ctx.getSharedPreferences("yu_ext_update_never", 0).getStringSet("keys", emptySet())!!.contains(key))
        // Background / bulk update: no popup, declined.
        val third = ask(ExtensionReview.Mode.IF_RISKY)
        assertFalse(runBlocking { third.await() })
        settle(1_000)
        assertFalse("no popup after Never show again", has("extension_review"))
        // Its own Update button still asks.
        val own = ask(ExtensionReview.Mode.ALWAYS)
        wait("own Update still asks") { has("extension_review") }
        click("extension_review_cancel")
        runBlocking { own.await() }
        log("R39EXT_RESULT_C PASS")
    }

    @Test fun d_items10_26_9_sameNameCopiesFoldAndEveryProfileSeesThem() {
        iaBytes = runCatching {
            val ia = runBlocking { ExtensionSources.repoPlugins(ExtensionManager.DEFAULT_REPO).second }
                .first { it.internalName == ExtensionManager.DEFAULT_INTERNAL_NAME }
            NetworkClient.get(ctx).newCall(Request.Builder().url(ia.url).build()).execute().use { it.body.bytes() }
        }.onFailure { log("download failed: $it") }.getOrDefault(ByteArray(0))
        assumeTrue("Internet Archive extension could not be downloaded (no network)", iaBytes.size > 1024)
        startServer()
        FirstRun.toTabs(rule)
        val before = ExtensionManager.state.value.installed.size
        // Item 10: three copies of one name from three repositories all install (the old cap refused the third).
        listOf("a", "b", "c").forEach { r ->
            val remote = RemoteExtension(
                internalName = ExtensionManager.DEFAULT_INTERNAL_NAME, name = "Internet Archive",
                url = "$base/r39$r/ia.cs3", version = 1,
                repoUrl = "$base/r39$r/repo.json", repoName = "Yu R39 repo $r", origin = "community",
            )
            val ext = runBlocking { ExtensionManager.install(ctx, remote, ExtensionReview.Mode.AUTO) }
            installedKeys += ext.key
            log("d installed ${ext.key} loaded=${ExtensionManager.state.value.info(ext.key).loaded}")
        }
        val same = ExtensionManager.state.value.installed.filter { it.name.trim().equals("Internet Archive", true) }
        log("d same-name copies=${same.size} installed before=$before now=${ExtensionManager.state.value.installed.size}")
        assertTrue("three copies installed: ${same.map { it.repoName }}", same.size >= 3)
        val names = ExtensionManager.providers().map { it.name }.filter { it.startsWith("Internet Archive") }
        log("d providers=$names")
        assertTrue("every copy is a source: $names", names.size >= 3)
        // Item 26: one entry, opening to every copy with its origin.
        fun checkSheet(shot: String): Int {
            FirstRun.toTabs(rule)
            FirstRun.tapVisible(rule, "nav_tab_yumix"); settle()
            wait("Show videos from button", 120_000) { has("online_filter") }
            FirstRun.tapVisible(rule, "online_filter"); wait("sheet") { has("online_filter_sheet") }
            val group = "online_filter_group_Internet Archive"
            runCatching { rule.onAllNodesWithTag("online_filter_sheet", true)[0] }
            wait("one folded entry for the name: ${tagsWith("online_filter_")}") { has(group) }
            assertTrue("copies hidden until opened", tagsWith("online_filter_member_").isEmpty())
            click(group)
            wait("copies listed") { tagsWith("online_filter_member_").size >= 3 }
            val members = tagsWith("online_filter_member_")
            val host = server!!.hostName
            val withOrigin = runCatching {
                rule.onAllNodes(SemanticsMatcher("origin") { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(host) } == true
                }, true).fetchSemanticsNodes().size
            }.getOrDefault(0)
            log("d sheet members=$members originRows=$withOrigin")
            assertTrue("each test copy shows where it came from ($host)", withOrigin >= 3)
            FirstRun.shot(shot)
            inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); settle()
            return members.size
        }
        val mainCount = checkSheet("r39_ext_d_same_name")
        // Item 9: a second profile sees every extension too.
        assertFalse("per-profile scoping off", ProfileScope.enabled())
        val p = Profiles.add(ctx, "Yu R39 Second", dev.asfakul.yumeiro.ui.theme.AccentTone.entries.first()).id.also { addedProfiles += it }
        Profiles.select(ctx, p)
        rule.runOnUiThread { ProfileSession.chosen.value = true }
        rule.activityRule.scenario.recreate(); settle(1_500)
        if (has("profile_gate")) { rule.onAllNodesWithTag("profile_pick_$p", true)[0].performClick(); settle(1_500) }
        val secondNames = ExtensionManager.providers().map { it.name }
        assertTrue("second profile has every copy", names.all { it in secondNames })
        val secondCount = checkSheet("r39_ext_d_second_profile")
        assertEquals("second profile's Show videos from has the same copies", mainCount, secondCount)
        log("R39EXT_RESULT_D PASS copies=$mainCount")
    }

    private companion object { const val BRIDGE = "yu-r39-extensions" }
}
