/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.navigation.NavRequests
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
 * GROUP Z (r37) promo captures: the real app in the new Yumekage theme with real CloudStream anime extensions from
 * their public repositories, real loaded Yumix rows, two real episodes playing full screen (Solo Leveling and Demon
 * Slayer) with the new action row under the seek bar and the intro/outro marks, Library categories holding the real
 * titles, Website settings (Ad blocking, WebView safety), the Yumekage theme picker, Who's watching? and a real
 * YouTube Music song with its artwork in Now Playing. Each capture waits for what it shows and logs
 * `R37Z_SHOT name ok|missing`; the test fails only if the two anime streams or the song did not play.
 * Not a feature test. Log tag YuR37Z.
 */
@RunWith(AndroidJUnit4::class)
class GroupZR37ShotsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv get() = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    private val form get() = if (tv) "tv" else "phone"
    private fun log(s: String) = Log.i("YuR37Z", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 20_000) = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 5_000) { SystemClock.uptimeMillis() > until } } }
    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private val ok = ArrayList<String>()
    private val missing = ArrayList<String>()
    private val saved = ArrayList<OnlineItem>()
    private var modeBefore: ThemeMode? = null

    /** A person closes an extension's own "support us" pop-up (phisher98 repo) and Android's one-time full-screen
     *  notice before looking at the screen; the captures must show the app, not those. */
    private fun clearOverlays() {
        val d = UiDevice.getInstance(inst)
        for (t in listOf("Maybe Later", "Maybe later", "Got it")) runCatching { d.findObject(By.text(t))?.let { it.click(); pause(900); log("closed overlay '$t'") } }
    }
    private fun snap(name: String, shows: Boolean) {
        clearOverlays()
        rule.waitForIdle()
        FirstRun.shot("r37z_${form}_$name")
        if (shows) ok += name else missing += name
        log("R37Z_SHOT ${form}_$name ${if (shows) "ok" else "missing"} · ${FirstRun.onScreen(rule).take(260)}")
    }
    private fun step(name: String, block: () -> Unit) = runCatching(block).onFailure {
        missing += name; log("R37Z_SHOT ${form}_$name error ${it.javaClass.simpleName}: ${it.message?.take(300)}")
    }
    private fun back(n: Int = 1) = repeat(n) { FirstRun.shell("input keyevent 4"); pause(1_000) }
    private fun tab(t: String) { FirstRun.clickTag(rule, t); pause(1_500) }
    private fun showControls() { runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }; pause(1_200) }
    private fun videosOnline() {
        tab("nav_tab_yumix")
        rule.waitUntil(20_000) { has("space_tile_yumix") || has("yumix_logo") || has("online_home") }
        if (!has("online_home")) {
            if (!has("space_tile_yumix")) FirstRun.clickTag(rule, "yumix_logo")
            rule.waitUntil(15_000) { has("space_tile_yumix") }
            FirstRun.clickTag(rule, "space_tile_yumix")
        }
        waitTag("online_home", 30_000)
    }

    /** The title [query] on the extension called [api], from a real search on it (poster included). */
    private fun find(api: String, query: String): OnlineItem? = runBlocking {
        val p = APIHolder.allProviders.toList().firstOrNull { it.name == api } ?: return@runBlocking null
        val hits = withTimeoutOrNull(60_000) { OnlineRepository.search(query, listOf(p)).toList() }.orEmpty().flatMap { it.items }
        log("find $api '$query': ${hits.take(5).map { it.name }}")
        hits.firstOrNull { it.name.equals(query, true) } ?: hits.firstOrNull { it.name.contains(query, true) }
    }

    /** Opens the real details page, plays the first episode full screen and captures it with the controls showing. */
    private fun playTitle(name: String, item: OnlineItem, seekMs: Long) {
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(item.url, item.api, item.name) }
        runCatching { rule.waitUntil(90_000) { has("online_detail_play") || has("online_episode") || has("online_detail_error") } }
        pause(8_000); clearOverlays(); pause(1_500)
        snap("${name}_details", has("online_detail_screen") && (has("online_episode") || has("online_detail_play")))
        PlaybackDiagnostics.reset("")
        if (has("online_detail_play")) FirstRun.clickTag(rule, "online_detail_play") else FirstRun.clickTag(rule, "online_episode")
        rule.waitUntil(150_000) { PlaybackDiagnostics.state.value.firstFrame || PlaybackDiagnostics.state.value.error != null }
        val playing = PlaybackDiagnostics.state.value.firstFrame
        log("$name playing uri=${PlaybackDiagnostics.state.value.uri.take(120)} error=${PlaybackDiagnostics.state.value.error}")
        rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(seekMs) }
        pause(9_000)
        if (!tv) {
            // Full screen (landscape) with the r37 action row under the seek bar.
            showControls()
            if (has("video_fullscreen_btn")) { FirstRun.clickTag(rule, "video_fullscreen_btn"); pause(4_000) }
        }
        snap("${name}_playing", playing && has("video_player_root"))
        showControls()
        runCatching { rule.waitUntil(8_000) { has("video_action_row") } }
        snap("${name}_controls", playing && has("video_player_root") && has("video_action_row"))
        log("$name marks=${has("video_seek_marks")} actions=${count("video_action_row")}")
        pause(20_000) // counts toward Continue watching
        rule.runOnUiThread { vm().closeVideoPlayer() }
        pause(3_000)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { vm().closeVideoPlayer() } }
        runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        saved.forEach { runCatching { OnlineBookmarks.remove(ctx, it.api, it.url) } }
        modeBefore?.let { m -> runCatching { ThemeSettings.setMode(ctx, m) } }
        log("R37Z_SUMMARY ok=${ok.size} $ok missing=$missing")
    }

    @Test fun r37PromoShots() {
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        ThemeSettings.init(ctx); modeBefore = ThemeSettings.mode.value
        rule.runOnUiThread { ThemeSettings.setMode(ctx, ThemeMode.YUMEKAGE) }
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)
        ExtensionManager.start(ctx)
        runBlocking { ExtensionManager.ensureLoaded(ctx) }
        for (url in GroupZPromoShotsDeviceTest.EXT) runCatching { runBlocking { ExtensionManager.installFromUrl(ctx, url, ExtensionReview.Mode.AUTO) } }
            .onSuccess { log("install ok ${url.substringAfterLast('/')}") }.onFailure { log("install fail ${url.substringAfterLast('/')}: ${it.message?.take(160)}") }
        log("installed: ${ExtensionManager.state.value.installed.map { it.name }}")

        // Real titles from the extensions (with their posters) for playing and for the Library categories.
        val apis = listOf("HiAnime", "AniKoto", "KickassAnime", "AnimeSuge")
        fun first(q: String) = apis.firstNotNullOfOrNull { a -> runCatching { find(a, q) }.getOrNull() }
        val solo = first(SL)
        val demon = first(DS)
        val shelf = listOfNotNull(solo, demon) + listOf("Jujutsu Kaisen", "Frieren", "One Piece", "Chainsaw Man", "Spy x Family", "Kaiju No. 8")
            .mapNotNull { first(it) }
        val statuses = listOf(OnlineBookmarks.Status.WATCHING, OnlineBookmarks.Status.WATCHING, OnlineBookmarks.Status.WATCHING,
            OnlineBookmarks.Status.COMPLETED, OnlineBookmarks.Status.WATCHING, OnlineBookmarks.Status.PLAN, OnlineBookmarks.Status.WATCHING, OnlineBookmarks.Status.PLAN)
        shelf.forEachIndexed { i, it -> OnlineBookmarks.save(ctx, it, statuses.getOrElse(i) { OnlineBookmarks.Status.PLAN }); saved += it }
        log("shelf: ${shelf.map { it.name + " · " + (it.posterUrl?.take(40)) }}")

        // 1 Yumix with real rows and posters from every installed anime extension, in the Yumekage theme.
        step("yumix") {
            videosOnline()
            runCatching { rule.waitUntil(150_000) { count("online_poster") >= 8 } }
            pause(15_000); FirstRun.dismissPrompts(rule)
            snap("yumix", count("online_poster") >= 4)
        }
        // 2 Solo Leveling and 3 Demon Slayer playing full screen with the action row under the seek bar.
        step("solo") { playTitle("solo", solo ?: throw AssertionError("Solo Leveling not found"), SEEK_SL) }
        step("demon") { playTitle("demon", demon ?: throw AssertionError("Demon Slayer not found"), SEEK_DS) }
        // 4 Yumix with Continue watching after the two episodes.
        step("yumix_continue") {
            back(2); videosOnline(); pause(10_000)
            snap("yumix_continue", has("online_continue") || has("online_hero_resume"))
        }
        // 5 Library with the category tabs and the real saved titles; 6 the long-press category picker.
        step("library") {
            tab("nav_tab_library"); waitTag("library_screen_root")
            runCatching { rule.onAllNodesWithTag("library_video", true)[0].let { n -> n.performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.45f) } } }
            runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag("lib_cat_video")) }
            pause(8_000)
            snap("library", has("lib_cat_video") && hasText(SL))
            if (!tv) {
                runCatching { rule.onAllNodesWithTag("lib_shelf_title", true).onFirst().performTouchInput { longClick() } }
                if (waitTag("lib_cat_pick_sheet", 8_000)) { pause(1_500); snap("library_pick", true); back() }
            }
        }
        // 7 Website settings › Ad blocking (lists, rule count) and 8 WebView safety.
        step("adblock") {
            NavRequests.open("websites"); waitTag("site_tools", 20_000); pause(1_500)
            FirstRun.clickTag(rule, "site_tools"); waitTag("site_tools_sheet"); pause(800)
            FirstRun.clickTag(rule, "site_settings"); waitTag("site_settings_sheet"); pause(1_200)
            snap("site_settings", has("site_settings_sheet"))
            FirstRun.clickTag(rule, "site_adblock")
            waitTag("adblock_sheet"); pause(4_000)
            snap("adblock", has("adblock_sheet") && has("adblock_rule_count"))
            back(); pause(800)
            if (has("site_websafety")) {
                FirstRun.clickTag(rule, "site_websafety"); waitTag("websafety_sheet"); pause(1_500)
                snap("websafety", has("websafety_sheet")); back()
            }
            back(2)
        }
        // 9 The Yumekage theme set in Look & feel; 10 Who's watching?.
        step("themes") {
            dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.APPEARANCE)
            tab("nav_tab_settings"); pause(2_000)
            FirstRun.scrollTo(rule, "theme_yumekage_head"); pause(1_500)
            snap("themes", has("theme_yumekage_head"))
            back()
        }
        step("whos_watching") {
            dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch.request(dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category.WHOS_WATCHING)
            tab("nav_tab_settings"); waitTag("whos_watching_settings"); pause(1_500)
            snap("whos_watching", has("whos_watching_settings"))
            back()
        }
        // 11 A real song with its artwork playing in Now Playing (YouTube Music search for the NCS track).
        step("music") {
            tab("nav_tab_music"); waitTag("youtube_music_home", 30_000); pause(6_000)
            FirstRun.clickTag(rule, "topbar_search_action")
            waitTag("youtube_search")
            rule.onAllNodesWithTag("youtube_search", true).onFirst().performTextReplacement(SONG)
            runCatching { rule.onAllNodesWithTag("youtube_search", true).onFirst().performImeAction() }
            pause(3_000); if (has("ytmusic_suggestions_row")) FirstRun.clickTag(rule, "ytmusic_suggestions_row")
            runCatching { rule.waitUntil(40_000) { count("youtube_song") >= 2 } }
            pause(4_000)
            snap("music_search", count("youtube_song") >= 2)
            val i = rule.onAllNodesWithTag("youtube_song", true).fetchSemanticsNodes().indexOfFirst { n ->
                val t = n.config.toString(); t.contains("Sky High") && t.contains("Elektronomia")
            }.coerceAtLeast(0)
            rule.onAllNodesWithTag("youtube_song", true)[i].performClick()
            waitTag("now_playing_screen_root", 30_000)
            runCatching { rule.waitUntil(60_000) { vm().playbackState.value.isPlaying } }
            pause(10_000)
            snap("music_playing", has("now_playing_screen_root") && vm().playbackState.value.isPlaying)
        }
        log("R37Z_RESULT ok=${ok.size} missing=${missing.size} $missing")
        val must = listOf("solo_controls", "demon_controls", "music_playing")
        assertTrue("captures missing: ${must.filter { it !in ok }}", must.all { it in ok })
    }

    companion object {
        const val SL = "Solo Leveling"
        const val DS = "Demon Slayer"
        const val SONG = "NCS Elektronomia Sky High"
        const val SEEK_SL = 330_000L
        const val SEEK_DS = 610_000L
    }
}
