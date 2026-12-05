/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.YumixDefaults
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * GROUP Z (beta round 4, r35b) captures for the release mockups: the real app in the dark theme (Tsuki Night) on the
 * phone and TV emulators. The music player with the heart filled for a song outside the library (item 1), Settings →
 * Tracking (item 3), an extension's own page with the big banner and its header hidden on scroll (items 4-5), and the
 * round 4 pages Settings → YouTube, Language and Navigation bar. Each capture waits for what it claims and logs
 * `R35_SHOT name ok|missing`; the run fails when fewer than 5 are ok. Shots promo_<phone|tv>_r35_<name>.
 * Not a feature test (the GroupR35* / GroupR34* tests are). Log tag YuR35Shots.
 */
@RunWith(AndroidJUnit4::class)
class GroupZR35ShotsDeviceTest {
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(HangDumpRule()).around(StartupPermissionsRule()).around(rule)
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val tv get() = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private val form get() = if (tv) "tv" else "phone"
    private fun log(s: String) = Log.i("YuR35Shots", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private fun back() { FirstRun.shell("input keyevent 4"); Thread.sleep(1_000); rule.waitForIdle() }
    private val ok = ArrayList<String>()
    private val missing = ArrayList<String>()
    private var modeBefore: ThemeMode? = null
    private var clip: android.net.Uri? = null

    private class Sections(override var name: String) : MainAPI() {
        override var mainUrl = "https://yu-r35z-sections.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$mainUrl/trending" to "Trending", "$mainUrl/movies" to "Movies", "$mainUrl/latest" to "Latest Episodes")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, (1..10).map { i ->
                newMovieSearchResponse("${request.name} title $i", "$mainUrl/${request.name.hashCode()}/$i", TvType.Movie) {
                    posterUrl = "$mainUrl/poster/${request.name.hashCode()}-$i.jpg"
                }
            })
        override suspend fun search(query: String, page: Int): SearchResponseList = newSearchResponseList(emptyList(), false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Film", url, TvType.Movie, url)
    }

    private fun snap(name: String, shows: Boolean) {
        // A hint left by an earlier Back (for example "Press back again to exit") must not cover the capture.
        waitFor(10_000) { dev.asfakul.yumeiro.ui.components.AppMessages.current.value == null }
        rule.waitForIdle(); Thread.sleep(900)
        if (shows) { FirstRun.shot("promo_${form}_r35_$name"); ok += name } else { FirstRun.shot("r35z_${form}_missing_$name"); missing += name }
        log("R35_SHOT $name ${if (shows) "ok" else "missing"}")
    }

    @Before fun setUp() {
        ThemeSettings.init(ctx); modeBefore = ThemeSettings.mode.value
        inst.runOnMainSync { ThemeSettings.setMode(ctx, ThemeMode.DARK) }
        YumixDefaults.resetForTest()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Sections(NAME)))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        clip?.let { TestClip.remove(ctx, it, CLIP) }
        SourceHub.remove(BRIDGE)
        runCatching { inst.runOnMainSync { YumixDefaults.setPicked(ctx, null) } }
        modeBefore?.let { m -> runCatching { inst.runOnMainSync { ThemeSettings.setMode(ctx, m) } } }
    }

    /** Settings search → the page of [cat] (SettingsCatalog.Category name, lower case). */
    private fun openSettingsPage(query: String, cat: String): Boolean {
        runCatching { FirstRun.tapVisible(rule, "nav_tab_yumix") }
        if (!waitFor(20_000) { FirstRun.hasNav(rule, "nav_tab_yumix") }) return false
        runCatching { FirstRun.tapVisible(rule, "topbar_settings_action") }
        if (!waitFor(20_000) { has("settings_layer_home") }) return false
        if (!has("settings_search")) runCatching { FirstRun.tapVisible(rule, "settings_search_open") }
        if (!waitFor(10_000) { has("settings_search") }) return false
        rule.onAllNodesWithTag("settings_search", true).onFirst().performTextInput(query)
        val hit = SemanticsMatcher("Settings → $cat") { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { it.startsWith("settings_hit_${cat}_") || it == "settings_cat_$cat" } == true
        }
        if (!waitFor(10_000) { rule.onAllNodes(hit, true).fetchSemanticsNodes().isNotEmpty() }) return false
        rule.onAllNodes(hit, true).onFirst().performClick(); rule.waitForIdle()
        FirstRun.shell("input keyevent 111") // close the search keyboard if it stayed
        Thread.sleep(1_500)
        return true
    }

    private fun leaveSettings() { repeat(3) { if (has("settings_layer_home") || !FirstRun.hasNav(rule, "nav_tab_yumix")) back() } }

    @Test fun captureRound4Screens() {
        // 1. Music: a song from outside the library (as YouTube Music plays it), heart filled.
        clip = TestClip.put(ctx, CLIP, "yumeiro_test_clip.mp4")
        val song = AudioTrack(id = "yt:r35zshot", title = "Moonlit Avenue", artist = "Yumeiro sample", album = "YouTube Music",
            durationMs = 12_000, uri = clip.toString())
        rule.runOnUiThread { vm().playTrack(song, listOf(song)) }
        if (waitFor(30_000) { has("now_playing_favorite_button") }) {
            rule.onAllNodesWithTag("now_playing_favorite_button", true).onFirst().performClick()
            snap("music_liked", waitFor(5_000) { vm().playbackState.value.currentTrack?.isFavorite == true })
            // un-like again so the device keeps no sample in Favorites
            rule.onAllNodesWithTag("now_playing_favorite_button", true).onFirst().performClick(); rule.waitForIdle()
        } else snap("music_liked", false)
        runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        back(); back()
        FirstRun.toTabs(rule)

        // 2. An extension's own page with the big banner, then scrolled with the header out of the way.
        runCatching {
            FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
            FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
            waitFor(120_000) { has("online_filter") }
            FirstRun.tapVisible(rule, "online_filter")
            waitFor(20_000) { has("online_filter_sheet") }
            rule.onAllNodesWithTag("online_filter_$NAME", true)[0].performClick(); rule.waitForIdle()
        }
        snap("ext_banner", waitFor(60_000) { has("hue_page") && has("hue_banner") })
        if (!tv) {
            runCatching { rule.onAllNodesWithTag("online_home_list", true)[0].performTouchInput { swipeUp() } }
            snap("ext_scrolled", waitFor(5_000) { dev.asfakul.yumeiro.ui.screens.online.YumixHeader.hidden.value })
        }
        back(); back()
        FirstRun.toTabs(rule)

        // 3. Settings pages of this round: YouTube, Tracking, Language, Navigation bar.
        for ((name, q, cat, tag) in listOf(
            Quad("youtube", "Autoplay next", "youtube", "yt_settings_playback"),
            Quad("tracking", "Trakt", "tracking", "tracker_trakt"),
            Quad("language", "Language", "language", ""),
            Quad("navbar", "Navigation bar", "navigation", ""),
        )) {
            val opened = runCatching { openSettingsPage(q, cat) }.getOrDefault(false)
            snap(name, opened && (tag.isEmpty() || waitFor(15_000) { has(tag) }))
            leaveSettings(); FirstRun.toTabs(rule)
        }

        log("R35_SHOTS form=$form ok=${ok.size} $ok missing=$missing")
        assertTrue("too few round 4 captures: ok=$ok missing=$missing", ok.size >= 5)
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: String)

    companion object {
        private const val BRIDGE = "yu-r35z-ext"
        private const val NAME = "Yumeiro Sample Hub"
        private const val CLIP = "yumeiro_r35z_clip.mp4"
    }
}
