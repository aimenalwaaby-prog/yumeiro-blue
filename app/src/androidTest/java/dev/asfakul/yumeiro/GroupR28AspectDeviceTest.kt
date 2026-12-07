/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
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
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.AccessLadder
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.sources.SourceHub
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
import kotlin.math.abs

/**
 * R28 item 46 (owner: "in player, aspect ratio is not working, all three option is not working").
 *
 * An online stream (an extension's HLS link, 320×240 = 4:3, served locally) is played through the real title page and
 * Play button. For every Aspect ratio choice the test reads the pixels actually on screen (a screenshot of the player
 * area, so SurfaceView and TextureView are both measured as drawn, not as laid out) with playback paused:
 *  - Fit, Crop, Stretch and 100% Original must each show a different picture;
 *  - Fit leaves black bars at the sides of the wide player, Crop and Stretch don't;
 *  - 100% Original draws the stream at its own pixel size (320×240 px), centred.
 * Run once plain and once with Anime4K on (the GPU effect path), docked (phones) and full screen.
 * Log tag YuR28Aspect; ASPECT_<x>_RESULT PASS lines are the evidence.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR28AspectDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val hang = HangDumpRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val tag = System.nanoTime().toString().takeLast(6)
    private val title = "Yu Aspect Film $tag"
    private var hadA4k = false
    private fun log(s: String) = Log.i("YuR28Aspect", s)
    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun pause(ms: Long) { val until = System.currentTimeMillis() + ms; runCatching { rule.waitUntil(ms + 2_000) { System.currentTimeMillis() > until } } }

    class Hls(override var name: String, override var mainUrl: String, private val film: String) : MainAPI() {
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(listOf(newMovieSearchResponse(film, "$mainUrl/film", TvType.Movie)), false)
        override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse(film, url, TvType.Movie, "$mainUrl/hls/HLSPlaylist.m3u8")
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            callback(newExtractorLink(name, name, data, ExtractorLinkType.M3U8) { referer = mainUrl; quality = Qualities.Unknown.value })
            return true
        }
    }

    @Before fun setUp() {
        // Run 46296390278: Android's own "Viewing full screen" prompt covered the full-screen Fit picture and was
        // measured as picture. Mark it as seen (as RotationPlayerDeviceTest does) so only the player is on screen.
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        val files = inst.context.assets.list("reddit").orEmpty().associateWith { f -> inst.context.assets.open("reddit/$f").use { it.readBytes() } }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val f = files[request.url.encodedPath.substringAfterLast('/')]
                    ?: return MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html><body>ok</body></html>").build()
                val type = if (request.url.encodedPath.endsWith(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t"
                return MockResponse.Builder().code(200).addHeader("Content-Type", type).body(Buffer().write(f)).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        AccessLadder.forgetLearned()
        hadA4k = VideoPrefs.anime4k.value
    }

    @After fun tearDown() {
        rule.runOnUiThread {
            runCatching { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() }
            OnlineSession.end(); PlaybackSession.releaseNow()
        }
        VideoPrefs.setAnime4k(ctx, hadA4k)
        SourceHub.remove(BRIDGE)
        runCatching { server.close() }
    }

    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r28aspect_${what.replace(' ', '_')}")
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }

    private fun play() {
        FirstRun.toTabs(rule)
        val api = "YuAspect $tag"
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Hls(api, base, title)))
        OnlineRepository.clearCaches()
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult("$base/film", api, title) }
        wait("title page Play", 60_000) { has("online_detail_play") }
        FirstRun.tapVisible(rule, "online_detail_play")
        wait("first frame of the stream", 90_000) { PlaybackDiagnostics.state.value.firstFrame }
        pause(2_500)
        rule.runOnUiThread { PlaybackSession.playerForTest?.pause() }
        pause(800)
    }

    private fun control(t: String) {
        repeat(5) {
            if (!has(t) && !has("${t}_menu") && !has("video_more_btn")) runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }
            if (runCatching { rule.waitUntil(3_000) { has(t) || has("video_more_btn") }; true }.getOrDefault(false)) {
                if (has(t)) { rule.onAllNodesWithTag(t, true)[0].performClick(); return }
                if (!has("${t}_menu")) runCatching { rule.onAllNodesWithTag("video_more_btn", true)[0].performClick() }
                if (runCatching { rule.waitUntil(3_000) { has("${t}_menu") }; true }.getOrDefault(false)) {
                    rule.onAllNodesWithTag("${t}_menu", true)[0].performClick(); return
                }
                if (has("video_more_menu")) FirstRun.shell("input keyevent 4")
            }
        }
        FirstRun.shot("r28aspect_control_missing_$t")
        throw AssertionError("control '$t' never showed · ${FirstRun.onScreen(rule)}")
    }

    private fun pick(mode: Int) {
        control("video_aspect_ratio_btn")
        val item = "aspect_ratio_item_$mode"
        wait("aspect dialog", 8_000) { has(item) }
        runCatching { rule.onAllNodesWithTag(item, true)[0].performScrollTo(); rule.waitForIdle() }
        FirstRun.tapVisible(rule, item)
        wait("aspect dialog closed", 5_000) { !has(item) }
        // Let the toast and controls fade so only the picture is measured.
        pause(5_000)
    }

    /** What is drawn inside the player view: its screen rect, a 48×27 grey thumbnail, and the lit bounding box. */
    data class Shot(val boxW: Int, val boxH: Int, val thumb: IntArray, val litL: Int, val litT: Int, val litR: Int, val litB: Int, val leftBar: Double, val rightBar: Double) {
        val litW get() = litR - litL + 1
        val litH get() = litB - litT + 1
        override fun toString() = "box=${boxW}x$boxH lit=${litW}x$litH@($litL,$litT) bars L=${"%.1f".format(leftBar)} R=${"%.1f".format(rightBar)}"
    }

    private fun findPlayerView(v: View): PlayerView? {
        if (v is PlayerView && v.isShown && v.width > 0) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findPlayerView(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun lum(p: Int) = (((p shr 16) and 0xff) * 299 + ((p shr 8) and 0xff) * 587 + (p and 0xff) * 114) / 1000

    private fun shot(name: String): Shot {
        // The paused player keeps its controls; one tap on the picture hides them, so the whole picture can be
        // measured (runs 46324975692 / 46324977589: the full-screen time labels at 78 % were counted as picture, and
        // a 100% Original picture lay between the bands that avoid the controls).
        var clear = !has("video_player_back_btn")
        if (!clear) {
            // Tap an empty edge of the picture: the centre is the play/pause button (run 46328008084 resumed
            // playback there, so "the paused picture is steady" compared two different frames).
            runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performTouchInput { click(Offset(width * 0.06f, height * 0.5f)) } }
            clear = runCatching { rule.waitUntil(4_000) { !has("video_player_back_btn") }; true }.getOrDefault(false)
            rule.runOnUiThread { PlaybackSession.playerForTest?.pause() }
            pause(900)
        }
        val loc = IntArray(2); var w = 0; var h = 0
        rule.runOnUiThread {
            val pv = findPlayerView(rule.activity.window.decorView) ?: return@runOnUiThread
            pv.getLocationOnScreen(loc); w = pv.width; h = pv.height
        }
        assertTrue("player view on screen", w > 0 && h > 0)
        val full = inst.uiAutomation.takeScreenshot() ?: throw AssertionError("no screenshot")
        FirstRun.shot("r28aspect_$name")
        val x0 = loc[0].coerceIn(0, full.width - 1); val y0 = loc[1].coerceIn(0, full.height - 1)
        val cw = minOf(w, full.width - x0); val ch = minOf(h, full.height - y0)
        val box = Bitmap.createBitmap(full, x0, y0, cw, ch)
        val px = IntArray(cw * ch).also { box.getPixels(it, 0, cw, 0, 0, cw, ch) }
        // Bounding box of lit pixels (the picture), ignoring the outer 1 % (rounded corners, edge glow).
        // A paused player keeps its controls on screen (title row at ~10 %, seek buttons at 40-60 %, seek bar at
        // ~90 % of the height), and they are lit too: run 46292085034 measured Fit as 997 px wide when the
        // screenshot shows an 811 px picture. So the width is read only on rows the controls never cover
        // (22-36 % and 64-78 %) and the height only on the middle columns (46-54 %), between title and chip.
        var l = cw; var t = ch; var r = -1; var b = -1
        val mx = cw / 100; val my = ch / 100
        val rows = if (clear) (my until ch - my).toList() else (ch * 22 / 100 until ch * 36 / 100) + (ch * 64 / 100 until ch * 74 / 100)
        for (y in rows) for (x in mx until cw - mx) if (lum(px[y * cw + x]) > 24) { if (x < l) l = x; if (x > r) r = x }
        val cols = if (clear) (mx until cw - mx) else (cw * 46 / 100 until cw * 54 / 100)
        for (y in my until ch - my) for (x in cols) if (lum(px[y * cw + x]) > 24) { if (y < t) t = y; if (y > b) b = y }
        fun strip(from: Int, to: Int): Double { var s = 0L; var n = 0; for (y in ch / 4 until ch * 3 / 4) for (x in from until to) { s += lum(px[y * cw + x]); n++ }; return if (n == 0) 0.0 else s.toDouble() / n }
        val bar = maxOf(2, cw / 40)
        val small = Bitmap.createScaledBitmap(box, 48, 27, true)
        val thumb = IntArray(48 * 27).also { small.getPixels(it, 0, 48, 0, 0, 48, 27) }.map { lum(it) }.toIntArray()
        return Shot(cw, ch, thumb, l, t, r, b, strip(mx, mx + bar), strip(cw - mx - bar, cw - mx)).also { log("$name $it controlsHidden=$clear") }
    }

    private fun diff(a: Shot, b: Shot) = a.thumb.indices.sumOf { abs(a.thumb[it] - b.thumb[it]) }.toDouble() / a.thumb.size

    private fun allModes(label: String) {
        pick(AspectRatioFrameLayout.RESIZE_MODE_FIT); val fit = shot("${label}_fit")
        val fit2 = shot("${label}_fit_again")
        pick(AspectRatioFrameLayout.RESIZE_MODE_ZOOM); val crop = shot("${label}_crop")
        pick(AspectRatioFrameLayout.RESIZE_MODE_FILL); val fill = shot("${label}_stretch")
        pick(AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH); val orig = shot("${label}_original")
        val still = diff(fit, fit2)
        log("$label diffs still=$still fit/crop=${diff(fit, crop)} fit/fill=${diff(fit, fill)} crop/fill=${diff(crop, fill)} fit/orig=${diff(fit, orig)}")
        assertTrue("$label: the paused picture is steady (still=$still)", still < 3.0)
        assertTrue("$label: a picture is drawn in Fit: $fit", fit.litW > fit.boxW / 4 && fit.litH > fit.boxH / 4)
        // The player is wider than 4:3, so Fit letterboxes at the sides.
        assertTrue("$label: Fit leaves black bars at the sides: $fit", fit.leftBar < 12 && fit.rightBar < 12 && fit.litW < fit.boxW * 0.92)
        assertTrue("$label: Crop differs from Fit (diff ${diff(fit, crop)})", diff(fit, crop) > 6.0)
        assertTrue("$label: Crop covers the sides: $crop", crop.litW >= crop.boxW * 0.95)
        assertTrue("$label: Stretch differs from Fit (diff ${diff(fit, fill)})", diff(fit, fill) > 6.0)
        assertTrue("$label: Stretch covers the sides: $fill", fill.litW >= fill.boxW * 0.95)
        assertTrue("$label: Stretch differs from Crop (diff ${diff(crop, fill)})", diff(crop, fill) > 3.0)
        assertTrue("$label: 100% Original differs from Fit (diff ${diff(fit, orig)})", diff(fit, orig) > 3.0)
        var sw = 320
        inst.runOnMainSync { sw = PlaybackSession.playerForTest?.videoSize?.width?.takeIf { it > 0 } ?: 320 } // the player lives on main
        assertTrue("$label: 100% Original is the stream's own width ($sw px): $orig", abs(orig.litW - sw) <= maxOf(12, sw / 10))
    }

    private fun run(label: String) {
        play()
        if (!Edition.isTv) { allModes("${label}_docked"); control("video_fullscreen_btn"); pause(2_500) }
        allModes("${label}_full")
    }

    @Test fun a_everyChoiceChangesTheDrawnPicture() {
        VideoPrefs.setAnime4k(ctx, false)
        run("plain")
        log("ASPECT_A_RESULT PASS")
    }

    @Test fun b_sameWithTheGpuPictureEffects() {
        VideoPrefs.setAnime4k(ctx, true)
        run("anime4k")
        log("ASPECT_B_RESULT PASS")
    }

    private companion object { const val BRIDGE = "yu-r28-aspect" }
}
