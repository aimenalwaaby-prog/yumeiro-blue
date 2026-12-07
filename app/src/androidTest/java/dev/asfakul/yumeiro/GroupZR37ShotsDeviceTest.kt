/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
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
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsLaunch
import org.junit.After
import org.junit.FixMethodOrder
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * GROUP Z (r37) promo captures: the real app in the new Yumekage theme with real CloudStream anime extensions from
 * their public repositories, real loaded Yumix rows, two real episodes playing full screen (Solo Leveling and Demon
 * Slayer) with the new action row under the seek bar and the intro/outro marks, Library categories holding the real
 * titles, Website settings (Ad blocking, WebView safety), the Yumekage theme picker, Who's watching? and a real song
 * with its cover art in Now Playing ("Night Owl" by Broke For Free, CC BY 3.0, from the Internet Archive; YouTube asks
 * CI emulators to confirm they are not a bot, so a YouTube song can't play there). Each capture waits for what it shows and logs
 * `R37Z_SHOT name ok|missing`; each test fails only if its must-have captures (the two anime streams; the theme and the song) are missing.
 * Not a feature test. Log tag YuR37Z.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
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
    private var song: android.net.Uri? = null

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
    /** Shows the controls with one tap only when they are hidden (a tap on shown controls pauses on phones). Then
     *  makes sure the episode is still playing, so the capture shows the pause button of a running stream. */
    private fun showControls() {
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { if (!it.isPlaying) it.play() } }
        // The controls hide by themselves after a few seconds: (re)show them right before each capture.
        for (i in 0 until 3) {
            if (has("video_action_row")) break
            // TV: a remote has no touch; D-pad Up on the player shows the controls without pausing.
            if (tv) runCatching { inst.uiAutomation.executeShellCommand("input keyevent KEYCODE_DPAD_UP").close() }
            else runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            runCatching { rule.waitUntil(2_500) { has("video_action_row") } }
        }
        pause(700) // the caption layer slides up in 160 ms; the controls fade in
    }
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
    private val liftOk = mutableMapOf<String, Boolean>()
    private var barOk: Boolean? = null

    /** Window y of the bottom of the player's caption layer (after its lift), or null if no player view. */
    private fun captionLift(): Float? {
        var out: Float? = null
        rule.runOnUiThread {
            fun walk(v: android.view.View) {
                if (v is androidx.media3.ui.PlayerView) {
                    v.subtitleView?.let { sv ->
                        val loc = IntArray(2).also { sv.getLocationInWindow(it) }
                        out = loc[1] + sv.height.toFloat()
                    }
                    return
                }
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(rule.activity.window.decorView)
        }
        return out
    }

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
        // Captured only once the episode really plays on past the seek point (a source switch or a "Resumed at" note
        // must be over): position moving, duration known, for three checks in a row.
        var steady = 0
        var last = -1L
        runCatching { rule.waitUntil(90_000) {
            var pos = -1L; var dur = 0L; var playing = false
            rule.runOnUiThread { PlaybackSession.playerForTest?.let { pos = it.currentPosition; dur = it.duration; playing = it.isPlaying } }
            steady = if (playing && dur > 0 && pos > seekMs / 2 && pos > last) steady + 1 else 0
            last = pos; SystemClock.sleep(700); steady >= 3
        } }
        log("$name steady=$steady pos=$last")
        pause(7_000)
        if (!tv) {
            // Full screen (landscape) with the r37 action row under the seek bar.
            // Controls can already be up after the seek; one tap then hides them, so try until the button shows.
            for (i in 0 until 4) {
                if (has("video_fullscreen_btn")) { FirstRun.clickTag(rule, "video_fullscreen_btn"); pause(4_000); break }
                runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }; pause(1_200)
            }
            rule.runOnUiThread { PlaybackSession.playerForTest?.let { if (!it.isPlaying) it.play() } }; pause(1_500)
        }
        snap("${name}_playing", playing && has("video_player_root"))
        showControls()
        runCatching { rule.waitUntil(8_000) { has("video_action_row") } }
        snap("${name}_controls", playing && has("video_player_root") && has("video_action_row"))
        // Captions sit above the seek track while the controls show (r37 Z: they were drawn over the action row).
        val lift = captionLift()
        val barTop = runCatching { rule.onAllNodesWithTag("video_seekbar", true)[0].fetchSemanticsNode().boundsInWindow.top }.getOrNull()
        log("$name caption layer bottom=$lift seek track top=$barTop row=${has("video_action_row")}")
        if (lift != null && barTop != null && has("video_action_row")) liftOk[name] = lift <= barTop + 2f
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
        song?.let { u -> runCatching { ctx.contentResolver.delete(u, null, null) } }
        log("R37Z_SUMMARY ok=${ok.size} $ok missing=$missing")
    }

    private fun start() {
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        ThemeSettings.init(ctx); modeBefore = ThemeSettings.mode.value
        rule.runOnUiThread { ThemeSettings.setMode(ctx, ThemeMode.YUMEKAGE) }
        FirstRun.toTabs(rule, 120_000)
        FirstRun.dismissPrompts(rule)
    }
    private fun settingsHome() {
        if (has("settings_home")) return
        tab("nav_tab_settings"); waitTag("settings_home", 15_000)
    }
    private fun settingsCat(cat: String) {
        settingsHome(); FirstRun.scrollTo(rule, "settings_cat_$cat"); FirstRun.tapVisible(rule, "settings_cat_$cat"); pause(1_800)
    }

    /** The app's own pages from a fresh start: Look & feel (Yumekage), Who's watching?, Website settings, a real song. */
    @Test fun a_appPages() {
        start()
        // From the Library tab, as a person would: Settings › Look & feel.
        tab("nav_tab_library"); waitTag("library_screen_root"); pause(1_500)
        step("themes") {
            SettingsLaunch.request(SettingsCatalog.Category.APPEARANCE)
            tab("nav_tab_settings"); pause(2_500)
            log("R37Z_NAV library->settings yumekage=${has("theme_yumekage_head")} home=${has("settings_home")}")
            if (!has("theme_yumekage_head")) settingsCat("appearance")
            FirstRun.scrollTo(rule, "theme_yumekage_head"); pause(1_500)
            snap("themes", has("theme_yumekage_head"))
            back(); pause(800)
        }
        step("whos_watching") {
            settingsCat("whos_watching"); waitTag("whos_watching_settings"); pause(1_500)
            snap("whos_watching", has("whos_watching_settings"))
            back(); pause(800)
        }
        // Website settings › Ad blocking (lists, rule count) and WebView safety.
        step("adblock") {
            settingsCat("websites"); waitTag("site_tools", 20_000); pause(1_500)
            FirstRun.clickTag(rule, "site_tools"); waitTag("site_tools_sheet"); pause(800)
            FirstRun.clickTag(rule, "site_settings"); waitTag("site_settings_sheet"); pause(1_200)
            snap("site_settings", has("site_settings_sheet"))
            FirstRun.clickTag(rule, "site_adblock")
            waitTag("adblock_sheet"); runCatching { rule.waitUntil(20_000) { !hasText("…") } }; pause(3_000)
            snap("adblock", has("adblock_sheet") && has("adblock_rule_count"))
            back(); pause(800)
            if (has("site_websafety")) {
                FirstRun.clickTag(rule, "site_websafety"); waitTag("websafety_sheet"); pause(1_500)
                snap("websafety", has("websafety_sheet")); back()
            }
            back(3)
        }
        // A real song with its own cover art playing in Now Playing.
        step("music") {
            song = putSong()
            val uri = song ?: throw AssertionError("song not saved")
            rule.runOnUiThread { vm().scanMedia() }
            runCatching { rule.waitUntil(40_000) { vm().rawAudioTracks.value.any { it.title == "Night Owl" } } }
            val t = vm().rawAudioTracks.value.firstOrNull { it.title == "Night Owl" }
                ?: AudioTrack(id = android.content.ContentUris.parseId(uri).toString(), title = "Night Owl", artist = "Broke For Free",
                    album = "Directionless EP", durationMs = 0, uri = uri.toString())
            log("song art=${t.albumArtUri} album=${t.albumId}")
            rule.runOnUiThread { vm().playTrack(t, listOf(t), 0) }
            waitTag("now_playing_screen_root", 30_000)
            runCatching { rule.waitUntil(30_000) { vm().playbackState.value.isPlaying } }
            pause(2_000)
            // Seek once it really plays (a start position given before the file is prepared can land at the end on TV).
            // The waits above can outlast the song on a slow emulator: seek and resume right before the capture.
            rule.runOnUiThread { vm().seekTo(62_000); if (!vm().playbackState.value.isPlaying) vm().togglePlayPause() }
            pause(3_500)
            // playbackState carries position 0 by design (only progress UI reads playbackPositionMs).
            log("song playing=${vm().playbackState.value.isPlaying} pos=${vm().playbackPositionMs.value}")
            // The bar and the time label must tell the same position (r37 Z capture showed a full bar at 02:39).
            val st = vm().playbackState.value
            val bar = runCatching { rule.onAllNodesWithTag("now_playing_seek_slider", true)[0].fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current }.getOrNull()
            val pos = vm().playbackPositionMs.value
            log("song bar=$bar pos=$pos dur=${st.durationMs} playing=${st.isPlaying}")
            if (bar != null && st.durationMs > 0) barOk = kotlin.math.abs(bar * st.durationMs - pos) < 3_000
            snap("music_playing", (has("now_playing_screen_root") || hasText("Night Owl")) &&
                st.currentTrack?.title == "Night Owl" && st.isPlaying)
            rule.runOnUiThread { vm().closeNowPlaying() }; pause(1_500)
            runCatching { rule.runOnUiThread { vm().stopPlayback() } }
        }
        log("R37Z_RESULT_A ok=${ok.size} missing=${missing.size} $missing")
        val must = listOf("themes", "music_playing")
        assertTrue("captures missing: ${must.filter { it !in ok }}", must.all { it in ok })
        assertTrue("Now Playing bar and time disagree", barOk != false)
    }

    private fun putSong(): android.net.Uri? {
        listOf("android.permission.READ_MEDIA_AUDIO", "android.permission.READ_EXTERNAL_STORAGE")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        if (Build.VERSION.SDK_INT < 29) return null
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "Broke_For_Free_-_01_-_Night_Owl.mp3")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg"); put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Broke For Free")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        val c = java.net.URL(SONG_URL).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 90_000; c.instanceFollowRedirects = true
        c.inputStream.use { i -> ctx.contentResolver.openOutputStream(uri)!!.use { o -> i.copyTo(o) } }
        // Done writing: MediaStore reads the file's own tags (title, artist, album, cover art).
        ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        return uri
    }

    /** Real anime streams from real extensions, Yumix, Library categories. */
    @Test fun b_streamShots() {
        start()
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
            snap("yumix", count("online_poster") >= 4 || count("online_hero_side") >= 2)
        }
        // 2 Solo Leveling and 3 Demon Slayer playing full screen with the action row under the seek bar.
        step("solo") { playTitle("solo", solo ?: throw AssertionError("Solo Leveling not found"), SEEK_SL) }
        step("demon") { playTitle("demon", demon ?: throw AssertionError("Demon Slayer not found"), SEEK_DS) }
        // 4 Yumix with Continue watching after the two episodes.
        step("yumix_continue") {
            back(2); videosOnline(); pause(6_000)
            runCatching { FirstRun.scrollTo(rule, "online_continue") }; pause(4_000)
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
        log("R37Z_RESULT ok=${ok.size} missing=${missing.size} $missing")
        val must = listOf("solo_controls", "demon_controls")
        assertTrue("captures missing: ${must.filter { it !in ok }}", must.all { it in ok })
        assertTrue("captions not lifted above the controls: $liftOk", liftOk.isNotEmpty() && liftOk.values.all { it })
    }

    companion object {
        const val SL = "Solo Leveling"
        const val DS = "Demon Slayer"
        const val SONG_URL = "https://archive.org/download/Directionless_EP-8295/Broke_For_Free_-_01_-_Night_Owl.mp3"
        const val SEEK_SL = 330_000L
        const val SEEK_DS = 610_000L
    }
}
