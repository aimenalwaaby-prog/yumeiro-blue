/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.Anime4kEffect
import dev.asfakul.yumeiro.player.Anime4kV2
import dev.asfakul.yumeiro.player.HeatGuard
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.player.VisualLook
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 34: the Anime4K V2 sheet in the real player has the visual presets (Default, Clarity, Noir, Neon, VHS,
 * CRT, Pixel). Each pick reaches the playing video's effect chain at once, playback keeps going with no error,
 * the Active line names it, Pixel shows its size slider, Default removes the look, and with Anime4K on a look
 * that sharpens or throws detail away (Clarity) replaces the restore pass instead of stacking on it.
 * Log tag YuLooks: LOOKS_CASE per look, LOOKS_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28LooksDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("YuLooks", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long, cond: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = waitFor(ms, cond)
        if (!ok) FirstRun.shot("looks_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · effects=${fx()} · ${FirstRun.onScreen(rule).take(400)}", ok)
    }
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 2_000) { SystemClock.uptimeMillis() > until } } }
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }
    private fun fx() = StreamMediaFactory.lastEffects.map { it.javaClass.simpleName + ((it as? VisualLook.Effect)?.let { e -> "(${e.look})" } ?: "") }
    private fun lookIn(): VisualLook.Look? = StreamMediaFactory.lastEffects.filterIsInstance<VisualLook.Effect>().firstOrNull()?.look
    private fun restoreIn() = StreamMediaFactory.lastEffects.any { it is Anime4kEffect || it is Anime4kV2.Effect }
    private fun activeText(): String = runCatching {
        rule.onAllNodesWithTag("a4k_active", true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    }.getOrNull().orEmpty()

    private var clip: Uri? = null
    private val title get() = NAME.substringBeforeLast('.')
    private var saved: Pair<Boolean, Boolean>? = null
    private var savedLook = VisualLook.Look.DEFAULT

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        saved = VideoPrefs.anime4k.value to VideoPrefs.resume.value
        savedLook = VisualLook.look.value
        VisualLook.setLook(ctx, VisualLook.Look.DEFAULT)
        VideoPrefs.setAnime4k(ctx, false)
        VideoPrefs.setResume(ctx, false)
        clip = TestClip.put(ctx, NAME)
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        saved?.let { (a, r) -> VideoPrefs.setAnime4k(ctx, a); VideoPrefs.setResume(ctx, r) }
        VisualLook.setLook(ctx, savedLook)
        clip?.let { TestClip.remove(ctx, it, NAME) }
    }

    private fun openClip() {
        if (!(has("space_tile_device_videos") && hasText(title))) {
            wait("Videos tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
            FirstRun.tapVisible(rule, "nav_tab_yumix")
            wait("video source switch", 20_000) { has("space_tile_device_videos") || has("yumix_logo") }
            if (!has("space_tile_device_videos")) FirstRun.tapVisible(rule, "yumix_logo")
            wait("device source", 15_000) { has("space_tile_device_videos") }
            FirstRun.tapVisible(rule, "space_tile_device_videos")
            repeat(4) {
                if (hasText(title)) return@repeat
                if (hasText("YumeiroTest")) runCatching { FirstRun.clickCard(rule, "YumeiroTest") }
                else if (has("video_rescan_btn")) runCatching { FirstRun.tapVisible(rule, "video_rescan_btn") }
                runCatching { rule.waitUntil(10_000) { hasText(title) || hasText("YumeiroTest") } }
            }
        }
        wait("the clip in Videos → Device", 30_000) { hasText(title) }
        PlaybackDiagnostics.reset("")
        FirstRun.clickCard(rule, title)
        wait("first frame", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.runOnUiThread { PlaybackSession.playerForTest?.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE }
    }

    /** Player ⋮ → Anime4K Enhancement V2 sheet. */
    private fun openSheet() {
        repeat(3) {
            if (has("a4k_sheet")) return
            if (!has("video_anime4k_btn") && !has("video_anime4k_menu") && !has("video_more_btn")) { runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }; waitFor(3_000) { has("video_anime4k_btn") || has("video_more_btn") } }
            if (has("video_anime4k_btn")) { runCatching { FirstRun.tapVisible(rule, "video_anime4k_btn") }; waitFor(6_000) { has("a4k_sheet") }; return@repeat }
            if (!has("video_anime4k_menu")) {
                if (!has("video_more_btn")) { runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }; waitFor(3_000) { has("video_more_btn") } }
                runCatching { FirstRun.tapVisible(rule, "video_more_btn") }
                waitFor(4_000) { has("video_anime4k_menu") }
            }
            runCatching { FirstRun.tapVisible(rule, "video_anime4k_menu") }
            waitFor(6_000) { has("a4k_sheet") }
        }
        wait("Anime4K V2 sheet", 5_000) { has("a4k_sheet") }
    }

    private fun pick(look: VisualLook.Look) {
        val tag = "a4k_look_${look.name}"
        wait("$tag in the sheet", 8_000) { has(tag) }
        runCatching { rule.onAllNodesWithTag(tag, true)[0].performScrollTo() }
        rule.onAllNodesWithTag(tag, true)[0].performClick()
        wait("$tag saved", 5_000) { VisualLook.look.value == look }
    }

    private fun playsOn(case: String) {
        // The test clip is 12 s and six looks take longer: start it over when it is near the end, so "stopped"
        // means the look stopped it, not that the clip ran out (TV run 46239720186: 11886 of 12000 ms).
        var restarted = false
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { if (it.duration > 0 && it.currentPosition > it.duration - 4_000) { it.seekTo(0); it.playWhenReady = true; restarted = true } } }
        // A seek buffers first (with a look on, the effect chain is rebuilt too); measure once it plays again.
        if (restarted) wait("$case: the clip plays again from the start", 10_000) { onPlayer { it.isPlaying && it.currentPosition > 200 } == true }
        val p0 = onPlayer { it.currentPosition } ?: 0
        pause(2_500)
        val p1 = onPlayer { it.currentPosition } ?: 0
        val err = PlaybackDiagnostics.state.value.toString()
        val advanced = p1 != p0
        log("LOOKS_CASE $case effects=${fx()} pos $p0→$p1 active='${activeText()}' heat=${HeatGuard.level.value}")
        assertTrue("$case: playback stopped (pos $p0→$p1) · $err", advanced)
        assertTrue("$case: player error · $err", onPlayer { it.playerError } == null)
    }

    @Test fun looksApplyInThePlayerAndDefaultRemovesThem() {
        openClip()
        openSheet()
        FirstRun.shot("looks_sheet")
        wait("visual presets section", 5_000) { has("a4k_looks") }
        val order = listOf(VisualLook.Look.NOIR, VisualLook.Look.NEON, VisualLook.Look.VHS, VisualLook.Look.CRT, VisualLook.Look.PIXEL, VisualLook.Look.CLARITY)
        for (look in order) {
            pick(look)
            val runs = VisualLook.plan(look, false, HeatGuard.level.value).look
            if (runs) {
                wait("$look in the playing video's effects", 10_000) { lookIn() == look }
                wait("Active line names $look", 5_000) { activeText().contains(look.label) }
            } else {
                // Hot device: the costly look waits, and the sheet says so.
                wait("$look waits on a hot device", 5_000) { has("a4k_look_hot") && lookIn() == null }
            }
            if (look == VisualLook.Look.PIXEL) wait("pixel size slider", 5_000) { has("a4k_look_pixel_size") }
            else assertTrue("pixel size slider only for Pixel", !has("a4k_look_pixel_size"))
            FirstRun.shot("looks_${look.name.lowercase()}")
            playsOn(look.name)
        }
        pick(VisualLook.Look.DEFAULT)
        wait("Default removes the look", 10_000) { lookIn() == null }
        playsOn("DEFAULT")
        log("LOOKS_RESULT PASS player")
    }

    @Test fun looksNeverStackASecondSharpenOnAnime4k() {
        org.junit.Assume.assumeTrue("HeatGuard blocks GPU upscaling on this run (${HeatGuard.level.value})", HeatGuard.allowGpuUpscale())
        VideoPrefs.setAnime4k(ctx, true)
        openClip()
        openSheet()
        wait("Anime4K restore pass in the chain", 10_000) { restoreIn() }
        pick(VisualLook.Look.CLARITY)
        if (VisualLook.plan(VisualLook.Look.CLARITY, true, HeatGuard.level.value).look) {
            wait("Clarity replaces the restore pass", 10_000) { lookIn() == VisualLook.Look.CLARITY && !restoreIn() }
        }
        playsOn("A4K+CLARITY")
        pick(VisualLook.Look.NOIR)
        wait("Noir runs after the restore pass", 10_000) { lookIn() == VisualLook.Look.NOIR && restoreIn() }
        val list = StreamMediaFactory.lastEffects
        val iRestore = list.indexOfFirst { it is Anime4kEffect || it is Anime4kV2.Effect }
        val iLook = list.indexOfFirst { it is VisualLook.Effect }
        assertTrue("look comes after the restore pass: ${fx()}", iRestore in 0 until iLook)
        playsOn("A4K+NOIR")
        FirstRun.shot("looks_a4k_noir")
        pick(VisualLook.Look.DEFAULT)
        wait("Default keeps Anime4K, drops the look", 10_000) { lookIn() == null && restoreIn() }
        log("LOOKS_RESULT PASS stack")
    }

    companion object { const val NAME = "yumeiro_test_clip.mp4" }
}
