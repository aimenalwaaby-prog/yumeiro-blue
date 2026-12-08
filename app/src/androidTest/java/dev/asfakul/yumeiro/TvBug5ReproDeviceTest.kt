/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.asfakul.yumeiro.ui.screens.TabPagerProbe
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * BUG-5 (owner report, docs/proposals/FEATURE-BUG-5-tv-ui.md) reproduced with a remote on the TV
 * emulator. Each test drives D-pad keys only (no taps, a TV has no touchscreen), records what had
 * focus after every key, and asserts what a working TV app does, so a failure is the reproduction:
 *  TV-5 a player opened on TV: full screen (ten-foot layout), never a portrait request;
 *  TV-2 b from the player controls, D-pad Up/Down/Left/Right reaches the full-screen button;
 *  TV-3 c Home: D-pad Right along a row stays on Home (does not move the tab pager to Music);
 *  TV-4 d the top-bar search on Home is reachable by D-pad and a query shows results or says why.
 * Runs only in TV layout (Yumeiro TV, or the phone app with Layout = TV). Log tag YuTvBug5:
 * TVB_STEP / TVB_CASE / TVB_RESULT lines, screenshots tvb_*.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class TvBug5ReproDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("YuTvBug5", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    /**
     * Tags of the focused node and its ancestors. Run 43908926085: the focusable node inside a tagged
     * button (TopAction, the player's More) carries no tag itself, so the focus on
     * topbar_search_action [1708,18,1796,106] read as node1573 [1712,22,1792,102].
     */
    private fun focused(): List<String> = runCatching {
        rule.onAllNodes(isFocused(), true).fetchSemanticsNodes().flatMap { n ->
            generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.toList()
        }
    }.getOrDefault(emptyList())
    /** Focus is on the app under the player (tab pages, top bar, rail). */
    private fun focusBehindPlayer(f: List<String>) = f.any { it == "tab_pager" || it == "tv_nav_rail" || it.startsWith("home_") || it.startsWith("topbar_") }
    /** Focused node as tag, else its text or content description, with its bounds (TV-4 needs the untagged ones). */
    private fun focusedInfo(): String = runCatching {
        rule.onAllNodes(isFocused(), true).fetchSemanticsNodes().joinToString("+") { n ->
            val c = n.config
            val name = c.getOrNull(SemanticsProperties.TestTag)
                ?: c.getOrNull(SemanticsProperties.Text)?.joinToString(" ")?.take(24)?.let { "'$it'" }
                ?: c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.take(24)?.let { "cd'$it'" }
                ?: "node${n.id}"
            val b = n.boundsInRoot
            "$name[${b.left.toInt()},${b.top.toInt()},${b.right.toInt()},${b.bottom.toInt()}]"
        }.ifEmpty { "-" }
    }.getOrDefault("?")
    private fun boundsOf(tag: String): String = runCatching {
        rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().joinToString { n -> val b = n.boundsInRoot; "[${b.left.toInt()},${b.top.toInt()},${b.right.toInt()},${b.bottom.toInt()}]" }
    }.getOrDefault("?")
    private fun key(k: String, wait: Long = 450) { FirstRun.shell("input keyevent KEYCODE_$k"); Thread.sleep(wait); runCatching { rule.waitForIdle() } }
    private var clip: Uri? = null
    private var setTv = false

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        FirstRun.toTabs(rule)
        // FINAL-31 (run 44662669318, api36 and api33-lowram): the BUG-5 checks are TV checks (a landscape TV
        // window, a remote). Until the final test this class only ran on the TV images; on a portrait phone
        // with Layout = TV, TV-5 ("the TV window is landscape") cannot hold and TV-2 / TV-3 drive D-pad focus
        // on a touch-mode phone. TV layout on phones runs where the window is TV-shaped (landscape).
        if (!dev.asfakul.yumeiro.Edition.isTv) {
            val dm = ctx.resources.displayMetrics
            assumeTrue("BUG-5 TV checks need a landscape TV window; this phone is portrait (${dm.widthPixels}x${dm.heightPixels})",
                dm.widthPixels > dm.heightPixels)
        }
        if (!dev.asfakul.yumeiro.Edition.isTv) {
            inst.runOnMainSync { dev.asfakul.yumeiro.ui.tv.TvMode.set(ctx, dev.asfakul.yumeiro.ui.tv.TvMode.Pref.TV) }
            setTv = true
        }
        runCatching { rule.waitUntil(15_000) { has("tv_nav_rail") } }
        assumeTrue("TV layout did not come up", has("tv_nav_rail"))
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        clip?.let { TestClip.remove(ctx, it, NAME) }
        if (setTv) inst.runOnMainSync { dev.asfakul.yumeiro.ui.tv.TvMode.set(ctx, dev.asfakul.yumeiro.ui.tv.TvMode.Pref.AUTO) }
    }

    /** Opens the test clip the way another app hands a video over (VIEW intent), until the first frame. */
    private fun openClip() {
        clip = TestClip.put(ctx, NAME)
        PlaybackDiagnostics.reset("")
        FirstRun.shell("am start -a android.intent.action.VIEW -d ${clip} -t video/mp4 -n ${ctx.packageName}/dev.asfakul.yumeiro.MainActivity")
        val ok = runCatching { rule.waitUntil(45_000) { PlaybackDiagnostics.state.value.firstFrame }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("tvb_no_first_frame")
        assertTrue("the clip never reached its first frame · ${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
        Thread.sleep(1_500)
    }

    private fun orientationName(o: Int) = when (o) {
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED -> "UNSPECIFIED"
        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT -> "USER_PORTRAIT"
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> "PORTRAIT"
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> "SENSOR_LANDSCAPE"
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE -> "LANDSCAPE"
        else -> o.toString()
    }

    /** Player root covers the whole window (± 2 px)? */
    private fun playerFillsWindow(): Pair<Boolean, String> {
        val root = rule.onAllNodes(isRoot(), true).fetchSemanticsNodes().maxByOrNull { it.size.height } ?: return false to "no root"
        val p = rule.onAllNodesWithTag("video_player_root", true).fetchSemanticsNodes().firstOrNull() ?: return false to "no video_player_root"
        val b = p.boundsInRoot
        val full = b.left <= 2f && b.top <= 2f && b.right >= root.size.width - 2f && b.bottom >= root.size.height - 2f
        return full to "player=${b.width.toInt()}x${b.height.toInt()}@${b.left.toInt()},${b.top.toInt()} window=${root.size.width}x${root.size.height}"
    }

    @Test fun a_tv5_playerOpensFullScreenWithoutPortrait() {
        openClip()
        var requested = 0; var cfg = 0
        rule.runOnUiThread { requested = rule.activity.requestedOrientation; cfg = rule.activity.resources.configuration.orientation }
        val (full, geo) = playerFillsWindow()
        val sw = ctx.resources.configuration.smallestScreenWidthDp
        FirstRun.shot("tvb_a_player")
        log("TVB_CASE a requested=${orientationName(requested)} configOrientation=$cfg sw=${sw}dp fullWindow=$full $geo fullscreenBtn=${has("video_fullscreen_btn")} focused=${focused()}")
        val portrait = requested == ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT || requested == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        assertTrue("TV-5: the player asked a TV for portrait (${orientationName(requested)}, sw=${sw}dp)", !portrait)
        assertTrue("TV-5: the player opened in the phone layout, not full screen ($geo)", full)
        assertTrue("TV-5: the TV window is not landscape (config orientation $cfg, $geo)", cfg == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        log("TVB_RESULT PASS a")
    }

    /**
     * TV-2. API 34 before the fix: the button was reachable (Down from the top row), but only in the
     * phone layout the portrait request forced. After TV-5 the TV player is always full screen and has
     * no toggle, so the check is that the remote reaches the top row and the bottom row of the controls.
     */
    @Test fun b_tv2_dpadReachesTopAndBottomControls() {
        openClip()
        key("DPAD_CENTER", 800) // controls up
        val walk = ArrayList<String>()
        val seen = HashSet<String>()
        var behind = false
        for (dir in listOf("DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_DOWN", "DPAD_DOWN", "DPAD_DOWN", "DPAD_DOWN", "DPAD_DOWN")) {
            if (!has("video_play_pause_btn") && !behind) key("DPAD_CENTER", 600)
            key(dir)
            val f = focused()
            seen += f
            if (focusBehindPlayer(f)) behind = true
            walk += "$dir→${focusedInfo()}"
        }
        FirstRun.shot("tvb_b_walk")
        // r44 N14: subtitles, CC, PiP and lock moved up next to the title; quality, audio and More moved under the seek bar.
        val top = seen.any { it == "video_subtitle_btn" || it == "video_quality_btn" || it == "video_more_btn" || it == "video_audio_track_btn" || it == "video_player_back_btn" }
        val bottom = seen.any { it == "video_seekbar" || it == "video_fullscreen_btn" }
        log("TVB_CASE b top=$top bottom=$bottom behindPlayer=$behind fullscreenBtn=${has("video_fullscreen_btn")} walk=$walk")
        assertTrue("TV-2: D-pad focus left the open player for the screen behind it: $walk", !behind)
        assertTrue("TV-2: D-pad Up never reached the top row of the controls: $walk", top)
        assertTrue("TV-2: D-pad Down never reached the seek bar: $walk", bottom)
        log("TVB_RESULT PASS b")
    }

    /** r37 item 21: on TV the action row under the seek bar is reached with D-pad Down and OK opens a button. */
    @Test fun b2_r37_dpadDownReachesTheActionRow() {
        openClip()
        key("DPAD_CENTER", 800)
        val rowTags = setOf("video_audio_track_btn", "video_subtitle_btn", "video_cc_btn", "video_speed_btn", "video_aspect_ratio_btn",
            "video_screen_lock_btn", "video_pip_btn", "video_quality_btn", "video_more_btn")
        var reached: String? = null
        val walk = ArrayList<String>()
        repeat(6) {
            if (reached != null) return@repeat
            if (!has("video_play_pause_btn")) key("DPAD_CENTER", 600)
            key("DPAD_DOWN")
            val f = focused()
            walk += "DOWN→${focusedInfo()}"
            reached = f.firstOrNull { it in rowTags }
        }
        FirstRun.shot("r37_21_tv_row_focus")
        log("R37_21_TV reached=$reached more=${has("video_more_btn")} row=${boundsOf("video_action_row")} seek=${boundsOf("video_seekbar")} walk=$walk")
        // r44 N14: the row ends with one More button (details, rotate, sleep, Anime4K, Open in), as the owner asked.
        assertTrue("item 21: D-pad Down reaches the action row: $walk", reached != null)
        // Right moves along the row and OK opens the focused button's sheet or list.
        key("DPAD_RIGHT"); val next = focused().firstOrNull { it in rowTags }
        log("R37_21_TV right=$next")
        assertTrue("item 21: Right stays in the row ($next)", next != null)
        log("TVB_RESULT PASS b2")
    }

    @Test fun c_tv3_dpadRightAlongAHomeRowStaysOnHome() {
        runCatching { rule.waitUntil(20_000) { has("home_screen_root") } }
        assumeTrue("Home did not show", has("home_screen_root"))
        val pageBefore = TabPagerProbe.page
        val walk = ArrayList<String>()
        key("DPAD_RIGHT"); key("DPAD_DOWN"); key("DPAD_DOWN")
        walk += "enter→${focused()} page=${TabPagerProbe.page}"
        var left = false
        repeat(14) { i ->
            key("DPAD_RIGHT", 400)
            val p = TabPagerProbe.page
            walk += "R${i + 1}→${focused().joinToString("+").ifEmpty { "-" }} page=$p"
            if (p != pageBefore) { left = true; return@repeat }
        }
        FirstRun.shot("tvb_c_row")
        log("TVB_CASE c pageBefore=$pageBefore pageAfter=${TabPagerProbe.page} leftHome=$left walk=$walk")
        assertTrue("TV-3: D-pad Right along a Home row moved the tab pager to page ${TabPagerProbe.page}: $walk", !left)
        log("TVB_RESULT PASS c")
    }

    @Test fun d_tv4_searchOnHomeIsReachableAndAnswers() {
        runCatching { rule.waitUntil(20_000) { has("home_screen_root") } }
        val walk = ArrayList<String>()
        var onSearch = false
        // A remote user is on a Home card, goes Up to the top bar, then Right to the magnifier.
        // Run 43908926085: the first Right from the rail already landed on the magnifier, so that walk
        // never tested Up from the page. Start on a card first (Right, Down, Down as in c).
        key("DPAD_RIGHT"); key("DPAD_DOWN"); key("DPAD_DOWN")
        walk += "start→${focusedInfo()}"
        val startedOnPage = focused().any { it.startsWith("home_") || it.startsWith("quick_card_") }
        for (dir in listOf("DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_UP", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_LEFT")) {
            key(dir)
            val f = focused()
            walk += "$dir→${focusedInfo()}"
            if ("topbar_search_action" in f) { onSearch = true; break }
        }
        log("TVB_STEP d startedOnPage=$startedOnPage search reachable=$onSearch walk=$walk topbarSearch=${boundsOf("topbar_search_action")} setup=${boundsOf("home_setup_card")} rail=${boundsOf("tv_nav_rail")}")
        if (onSearch) key("DPAD_CENTER", 1_000)
        val opened = has("topbar_search_input") || has("online_search_screen")
        var inputFocused = false; var typed = ""; var focusAfter = emptyList<String>(); var answered = false
        // r31+: on TV the magnifier opens Yumix's online search (online_search_input); older builds had the Home box.
        val online = has("online_search_screen")
        val input = if (online) "online_search_input" else "topbar_search_input"
        fun typedText() = runCatching {
            rule.onAllNodesWithTag(input, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        }.getOrDefault("")
        if (opened) {
            Thread.sleep(600); runCatching { rule.waitForIdle() }
            inputFocused = input in focused()
            FirstRun.shell("input text naruto"); Thread.sleep(800)
            // Run 43912693329: the box opened with nothing focused; the text went nowhere.
            typed = typedText()
            log("TVB_STEP d online=$online inputFocused=$inputFocused typed='$typed'")
            key("ENTER", 8_000)
            runCatching { rule.waitForIdle() }
            fun answer() = if (online) has("online_search_results") || has("online_search_empty") || hasText("“naruto”")
                else has("topbar_search_empty") || has("topbar_suggestions")
            answered = answer()
            // Run 43949571344 (tv-api24): the Leanback keyboard took the Enter key; a user presses its SEARCH key,
            // which is the IME search action.
            var path = "enter"
            if (!answered) {
                path = "ime_search"
                runCatching { rule.onAllNodesWithTag(input, true)[0].performImeAction() }
                runCatching { rule.waitUntil(20_000) { answer() } }
                answered = answer()
            }
            focusAfter = focused()
            log("TVB_STEP d path=$path focusAfterSubmit=$focusAfter answered=$answered")
        }
        FirstRun.shot("tvb_d_search")
        log("TVB_CASE d reachable=$onSearch opened=$opened screen=${FirstRun.onScreen(rule)}")
        assertTrue("TV-4: the search button on Home cannot be reached with the D-pad: $walk", onSearch)
        assertTrue("TV-4: the search box did not open", opened)
        assertTrue("TV-4: the search box opened without D-pad focus, so typing went nowhere (typed='$typed')", typed.contains("naruto") || (online && hasText("“naruto”")))
        assertTrue("TV-4: after Enter the search gave no visible answer", answered)
        // The online search steps its box aside once results answer; focus must stay on the search page (a
        // remote user goes Down to the results), never fall to the rail or the page behind.
        if (online) assertTrue("TV-4: after Enter focus left the search page: $focusAfter", "online_search_screen" in focusAfter)
        else assertTrue("TV-4: after Enter focus left the search box: $focusAfter", input in focusAfter)
        log("TVB_RESULT PASS d")
    }

    /**
     * TV-3 (NBUG-2b) cause: on TV the Spaces grid has 6 columns, so its second row is Sources, Downloads
     * and empty space. Run 43949571344 showed Right from `quick_card_downloads` landing on
     * `quick_card_ytmusic` in the row above; a remote user scrolling right then presses Center and
     * YouTube Music opens. Right at the end of a row must stay in that row.
     */
    @Test fun e_tv3_rightAtTheEndOfARowStaysInTheRow() {
        runCatching { rule.waitUntil(20_000) { has("quick_card_downloads") } }
        assumeTrue("Spaces grid did not show", has("quick_card_downloads"))
        try {
            key("DPAD_RIGHT") // leave touch mode so the tiles can take focus
            rule.onAllNodesWithTag("quick_card_downloads", true)[0].performSemanticsAction(SemanticsActions.RequestFocus)
            runCatching { rule.waitUntil(3_000) { "quick_card_downloads" in focused() } }
            val start = focused()
            log("TVB_STEP e start=${focusedInfo()} downloads=${boundsOf("quick_card_downloads")} ytmusic=${boundsOf("quick_card_ytmusic")}")
            assumeTrue("could not focus quick_card_downloads: $start", "quick_card_downloads" in start)
            val walk = ArrayList<String>()
            repeat(3) { key("DPAD_RIGHT"); walk += "R${it + 1}→${focusedInfo()}" }
            val end = focused()
            FirstRun.shot("tvb_e_row_end")
            log("TVB_CASE e walk=$walk")
            assertTrue("TV-3: Right at the end of the Spaces row left the row (YT Music one Center away): $walk",
                "quick_card_downloads" in end)
            log("TVB_RESULT PASS e")
        } finally { FirstRun.touchMode() }
    }

    companion object { const val NAME = "yumeiro_test_clip.mp4" }
}
