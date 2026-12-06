/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * GROUP Z (beta r28) captures for the release mockups: the real app, dark theme, real network. Real anime from the
 * real Zangetsu repository (HiAnime / AniKoto) next to a CloudStream extension, the Individual and Combined search
 * views for Solo Leveling, its details page, the episode playing with its controls and the Anime4K / picture sheet,
 * Home with Continue watching, Yumix discover shelves, YouTube's home with the "Smaller channels" feed, a YouTube
 * video on its watch page, YouTube Music, and the Settings search. Each capture waits for what it claims and logs
 * `R28_SHOT name ok|missing`; the run fails when an anime or YouTube capture is missing or fewer than 12 are ok.
 * Shots r28_<phone|tv>_<name>. Not a feature test. Log tag YuR28Shots.
 */
@RunWith(AndroidJUnit4::class)
class GroupZR28ShotsDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv get() = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private val form get() = if (tv) "tv" else "phone"
    private fun log(s: String) = Log.i("YuR28Shots", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 20_000) = waitFor(ms) { has(tag) }
    private fun waitFor(ms: Long, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 5_000) { SystemClock.uptimeMillis() > until } } }
    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private fun back(n: Int = 1) = repeat(n) { FirstRun.shell("input keyevent 4"); pause(1_000) }
    private fun tap(tag: String) { FirstRun.clickTag(rule, FirstRun.navTag(rule, tag)); pause(1_200) }
    private fun home() { tap("nav_tab_yumix"); waitTag("home_list", 30_000); FirstRun.dismissPrompts(rule) }
    private val ok = ArrayList<String>()
    private val missing = ArrayList<String>()
    private var modeBefore: ThemeMode? = null
    private var a4kBefore = false
    private val repos = ArrayList<String>()

    private fun snap(name: String, shows: Boolean) {
        rule.waitForIdle()
        FirstRun.shot("r28_${form}_$name")
        if (shows) ok += name else missing += name
        log("R28_SHOT ${form}_$name ${if (shows) "ok" else "missing"} · ${FirstRun.onScreen(rule).take(240)}")
    }
    private fun step(name: String, block: () -> Unit) = runCatching(block).onFailure {
        missing += name; log("R28_SHOT ${form}_$name error ${it.javaClass.simpleName}: ${it.message?.take(300)}")
    }

    private fun closePlayer() {
        runCatching { rule.runOnUiThread { vm().closeVideoPlayer() } }
        waitFor(15_000) { !has("video_player_root") }
    }

    /** The URL of [query] on the source called [api] (or starting with it), from a real search on it. */
    private fun find(api: String, query: String): Pair<String, String>? = runBlocking {
        val p = APIHolder.allProviders.toList().firstOrNull { it.name == api } ?: SourceHub.providers().firstOrNull { it.name.startsWith(api, true) }
            ?: return@runBlocking null
        val hits = withTimeoutOrNull(60_000) { OnlineRepository.search(query, listOf(p)).toList() }.orEmpty().flatMap { it.items }
        log("find ${p.name} '$query': ${hits.take(5).map { it.name }}")
        (hits.firstOrNull { it.name.equals(query, true) } ?: hits.firstOrNull { it.name.contains(query, true) })?.let { p.name to it.url }
    }

    @After fun tearDown() {
        closePlayer()
        runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        runCatching { VideoPrefs.setAnime4k(ctx, a4kBefore) }
        for (r in repos) runCatching { EcosystemRegistry.removeRepo(ctx, r) }
        modeBefore?.let { m -> runCatching { ThemeSettings.setMode(ctx, m) } }
        log("R28_SUMMARY ok=${ok.size} $ok missing=$missing")
    }

    @Test fun r28Shots() {
        ThemeSettings.init(ctx); modeBefore = ThemeSettings.mode.value
        rule.runOnUiThread { ThemeSettings.setMode(ctx, ThemeMode.DARK) }
        a4kBefore = VideoPrefs.anime4k.value
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)

        // Real sources: the Zangetsu repository (R28 item 19) and one CloudStream extension, as a person adds them.
        runBlocking {
            val r = EcosystemRegistry.addRepo(ctx, ZANGETSU)
            log("zangetsu repo ${r.isSuccess} ${r.exceptionOrNull()?.message}")
            if (r.isSuccess) repos += ZANGETSU
            EcosystemRegistry.available(ctx).filter { it.first.url == ZANGETSU && it.second.id in setOf("hianime", "anikoto") }
                .forEach { (repo, e) -> runCatching { EcosystemRegistry.install(ctx, repo, e).getOrThrow() }.onFailure { log("install ${e.id}: ${it.message}") } }
            ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
            runCatching { ExtensionManager.installFromUrl(ctx, CS_HIANIME, ExtensionReview.Mode.AUTO) }.onFailure { log("cs install: ${it.message}") }
        }
        log("sources: ${SourceHub.providers().map { it.name }}")

        // 1 Yumix with real rows and posters, each source with its logo (items 19, 21, 22).
        step("yumix") {
            home(); FirstRun.scrollTo(rule, "quick_card_hues"); tap("quick_card_hues")
            waitTag("online_home_list", 90_000)
            waitFor(150_000) { count("online_poster") >= 6 }
            pause(10_000); FirstRun.dismissPrompts(rule)
            snap("yumix", count("online_poster") >= 4)
        }
        // 2 Yumix discover shelves from the real hub (item 8).
        step("discover") {
            waitFor(60_000) { FirstRun.scrollTo(rule, "discover_row_hot"); has("discover_row_hot") }
            pause(5_000)
            snap("discover", has("discover_row_hot") && count("discover_shelf_error") == 0)
            runCatching { rule.onAllNodesWithTag("online_home_list", true).onFirst().performScrollToIndexSafe(0) }
        }
        // 3/4 Search Solo Leveling: Individual (a row per source) and Combined (one card per title) (item 4).
        step("search") {
            tap("topbar_search_action")
            assertTrue("search did not open", waitTag("online_search_input"))
            rule.onAllNodesWithTag("online_search_input", true).onFirst().performTextReplacement(SL)
            rule.onAllNodesWithTag("online_search_input", true).onFirst().performImeAction()
            // R31c item 9: the view is chosen in the Filters sheet; the shots set it directly.
            rule.runOnIdle { dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = true }
            waitFor(120_000) { count("online_poster") >= 3 }
            runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }; pause(8_000)
            snap("search_individual", hasText(SL) && (has("online_search_groups") || has("online_search_results") || count("online_poster") > 0))
            run {
                rule.runOnIdle { dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = false }
                waitFor(20_000) { count("online_search_combined_card") >= 1 }
                pause(3_000)
                snap("search_combined", has("online_search_combined") && count("online_search_combined_card") >= 1)
                rule.runOnIdle { dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = true }
            }
            back(2)
        }
        // 5–8 Solo Leveling: details, playing, controls, Anime4K / picture sheet (items 2, 27).
        step("solo") {
            val (api, url) = listOf("HiAnime", "AniKoto").firstNotNullOfOrNull { find(it, SL) } ?: ("HiAnime" to HIANIME_SL)
            rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(url, api, SL) }
            waitFor(90_000) { has("online_detail_play") || has("online_episode") || has("online_detail_error") }
            pause(8_000)
            snap("solo_details", has("online_detail_screen") && (has("online_episode") || has("online_detail_play")))
            VideoPrefs.setAnime4k(ctx, true)
            PlaybackDiagnostics.reset("")
            if (has("online_detail_play")) FirstRun.tapVisible(rule, "online_detail_play") else FirstRun.tapVisible(rule, "online_episode")
            waitFor(150_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
            val playing = PlaybackDiagnostics.state.value.firstFrame
            log("solo uri=${PlaybackDiagnostics.state.value.uri.take(120)} error=${PlaybackDiagnostics.state.value.error}")
            rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(SEEK_SL) }
            pause(9_000)
            snap("solo_playing", playing && has("video_player_root"))
            runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performSemanticsActionClick() }
            pause(1_200)
            snap("solo_controls", playing && has("video_player_root"))
            step("solo_picture") {
                if (!has("video_more_btn") && !has("video_anime4k_btn")) { runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performSemanticsActionClick() }; pause(800) }
                if (has("video_anime4k_btn")) FirstRun.tapVisible(rule, "video_anime4k_btn") else {
                    FirstRun.tapVisible(rule, "video_more_btn"); pause(800)
                    FirstRun.tapVisible(rule, "video_anime4k_menu")
                }
                pause(2_000)
                snap("solo_picture", hasText("Anime4K") || has("pic_reset_all"))
                back()
            }
            pause(20_000) // counts toward Continue watching
            closePlayer()
            back(2)
        }
        // 9 Home with Continue watching and one shared gutter (items 12, 21).
        step("home") {
            home(); pause(6_000)
            snap("home", has("home_list") && (hasText(SL) || has("home_continue") || has("continue_watching")))
        }
        // 10/11 YouTube home and the Smaller channels feed (item 33).
        step("youtube") {
            FirstRun.scrollTo(rule, "quick_card_youtube"); tap("quick_card_youtube")
            waitFor(90_000) { count("youtube_card") >= 3 }
            pause(6_000)
            snap("youtube_home", count("youtube_card") >= 2)
            if (waitTag("youtube_chip_rising", 15_000)) {
                FirstRun.tapVisible(rule, "youtube_chip_rising")
                waitFor(120_000) { has("youtube_feed_list") && count("youtube_card") >= 2 }
                pause(6_000)
                snap("youtube_smaller_channels", has("youtube_feed_list") && hasText("Smaller channels") && count("youtube_card") >= 1)
                FirstRun.tapVisible(rule, "youtube_chip_for_you"); pause(2_000)
            } else missing += "youtube_smaller_channels"
        }
        // 12 A real YouTube video on its watch page, one-line title (item 29).
        step("youtube_watch") {
            PlaybackDiagnostics.reset("")
            FirstRun.tapVisible(rule, "youtube_card")
            waitFor(120_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
            pause(8_000)
            snap("youtube_watch", PlaybackDiagnostics.state.value.firstFrame && has("video_player_root"))
            closePlayer(); back()
        }
        // 13 YouTube Music, real songs.
        step("music") {
            home(); FirstRun.scrollTo(rule, "quick_card_ytmusic"); tap("quick_card_ytmusic")
            waitFor(90_000) { count("youtube_song") + count("youtube_card") >= 3 || hasText("Quick picks") }
            pause(6_000)
            snap("music", has("youtube_music_home") && (count("youtube_song") + count("youtube_card") >= 2 || hasText("Quick picks")))
            back()
        }
        // 14/15 Settings: search that names the setting and its place, and the group bar (item 17).
        step("settings") {
            home(); tap("topbar_settings_action")
            waitTag("settings_screen_root", 15_000); pause(1_500)
            snap("settings", has("settings_home"))
            if (!has("settings_search")) FirstRun.tapVisible(rule, "settings_search_open")
            waitTag("settings_search", 10_000)
            rule.onAllNodesWithTag("settings_search", true).onFirst().performTextReplacement("subtitle")
            runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }; pause(2_000)
            snap("settings_search", has("settings_results"))
            back(2)
        }
        log("R28_RESULT ok=${ok.size} missing=${missing.size} $missing")
        val needed = listOf("solo_playing", "youtube_home")
        assertTrue("captures missing: ${needed.filter { it !in ok }}", needed.all { it in ok })
        assertTrue("only ${ok.size} captures show what they claim: $missing", ok.size >= 12)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performSemanticsActionClick() =
        performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToIndexSafe(i: Int) =
        runCatching { performScrollToIndex(i) }

    companion object {
        const val SL = "Solo Leveling"
        const val SEEK_SL = 330_000L
        const val HIANIME_SL = "https://hianime.fm/watch/solo-leveling-235"
        const val ZANGETSU = "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json"
        const val CS_HIANIME = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/HiAnime.cs3"
    }
}

/**
 * GROUP Z (beta r28, item 24): the app in Bangla, chosen in the app and not on the device. Home and Settings › Appearance
 * with the language picker, dark theme. Shots r28_<form>_bn_*. The pick is written before the activity starts (rule
 * order), the way the app finds it after its own restart.
 */
@RunWith(AndroidJUnit4::class)
class GroupZR28BanglaShotsDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun prefs() = ctx.getSharedPreferences("mt_language", Context.MODE_PRIVATE)
    private var before: String? = null
    @get:Rule(order = 0) val bangla = object : org.junit.rules.ExternalResource() {
        override fun before() {
            before = prefs().getString("tag", "")
            prefs().edit().putString("tag", "bn").commit()
            dev.asfakul.yumeiro.l10n.AppLanguage.resetCache(); dev.asfakul.yumeiro.l10n.Tr.reset()
        }
        override fun after() {
            prefs().edit().putString("tag", before ?: "").commit()
            runCatching { dev.asfakul.yumeiro.l10n.AppLanguage.resetCache(); dev.asfakul.yumeiro.l10n.Tr.reset() }
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val form get() = if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) "tv" else "phone"
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private var modeBefore: ThemeMode? = null

    @After fun tearDown() { modeBefore?.let { m -> runCatching { ThemeSettings.setMode(ctx, m) } } }

    private fun snap(name: String, shows: Boolean) {
        rule.waitForIdle(); SystemClock.sleep(800)
        FirstRun.shot("r28_${form}_bn_$name")
        Log.i("YuR28Shots", "R28_SHOT ${form}_bn_$name ${if (shows) "ok" else "missing"} · ${FirstRun.onScreen(rule).take(240)}")
        assertTrue("capture bn_$name does not show what it claims", shows)
    }
    private fun click(tag: String) {
        rule.onAllNodesWithTag(tag, true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); rule.waitForIdle()
    }

    @Test fun bangla() {
        ThemeSettings.init(ctx); modeBefore = ThemeSettings.mode.value
        rule.runOnUiThread { ThemeSettings.setMode(ctx, ThemeMode.DARK) }
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)
        assertTrue("the activity is not in Bangla", rule.activity.resources.configuration.locales[0].language == "bn")
        val settingsBn = rule.activity.getString(R.string.settings)
        waitFor(30_000) { has("home_list") }
        SystemClock.sleep(6_000)
        snap("home", has("home_list"))
        click(FirstRun.navTag(rule, "topbar_settings_action"))
        assertTrue("no Settings", waitFor(15_000) { has("settings_home") })
        SystemClock.sleep(1_000)
        snap("settings", has("settings_home") && hasText(settingsBn))
        FirstRun.scrollTo(rule, "settings_cat_language") // r34 item 15: Language has its own page
        click("settings_cat_language")
        assertTrue("no Language page", waitFor(15_000) { has("settings_page_language") })
        waitFor(15_000) { FirstRun.scrollTo(rule, "settings_language"); has("settings_language") }
        click("settings_language")
        assertTrue("no language picker", waitFor(10_000) { has("language_search") })
        snap("language_picker", has("language_search") && hasText("বাংলা"))
    }
}
