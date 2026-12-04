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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 35: a video watched before reopens with the "Resumed at … · Start over" notice, and the notice goes
 * away by itself a few seconds later, whatever the viewer does meanwhile. The real player on a device clip
 * (Videos → Device) left at 9 s:
 *  a playing: the notice shows, then is gone within [GONE_MS] of showing;
 *  b paused right after opening, controls tapped on and off: still gone within [GONE_MS];
 *  c back to the floating window and open again (same session): any notice that shows goes away too.
 * Log tag YuResumePill: RPILL_CASE lines with the measured time on screen, RPILL_RESULT PASS per test.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR28ResumePillDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("YuResumePill", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long, cond: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = waitFor(ms, cond)
        if (!ok) FirstRun.shot("rpill_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun pause(ms: Long) { val until = SystemClock.uptimeMillis() + ms; runCatching { rule.waitUntil(ms + 2_000) { SystemClock.uptimeMillis() > until } } }
    private fun back() = FirstRun.shell("input keyevent 4")
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }

    private var clip: Uri? = null
    private val title get() = NAME.substringBeforeLast('.')
    private var resumeBefore = true

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        resumeBefore = VideoPrefs.resume.value
        VideoPrefs.setResume(ctx, true)
        clip = TestClip.put(ctx, NAME)
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        VideoPrefs.setResume(ctx, resumeBefore)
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

    private fun closePlayer() {
        var presses = 0
        while (presses < 3 && !has("floating_close")) { back(); presses++; waitFor(4_000) { has("floating_close") } }
        wait("floating player after back", 10_000) { has("floating_close") }
        FirstRun.tapVisible(rule, "floating_close")
        wait("player closed", 15_000) { !has("video_player_root") && !has("video_floating_player") }
        pause(PlaybackSession.GRACE_MS + 1_500)
    }

    /** Plays the clip to 9 s, pauses (so closing is not "finished"), closes; the next open resumes there. */
    private fun watchTo9sAndClose() {
        openClip()
        rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(9_000) }
        wait("past 9 s", 10_000) { (onPlayer { it.currentPosition } ?: 0) >= 9_000 }
        pause(1_500)
        rule.runOnUiThread { PlaybackSession.playerForTest?.playWhenReady = false }
        closePlayer()
    }

    /** Waits for the notice; returns how long it stayed on screen (ms), or fails after [GONE_MS]. */
    private fun noticeGoesAway(case: String, during: () -> Unit = {}): Long {
        wait("$case: resume notice shows", 15_000) { has("video_resume_pill") }
        val shownAt = SystemClock.uptimeMillis()
        FirstRun.shot("rpill_${case}_shown")
        during()
        val gone = waitFor(GONE_MS) { !has("video_resume_pill") }
        val onScreen = SystemClock.uptimeMillis() - shownAt
        FirstRun.shot("rpill_${case}_after")
        log("RPILL_CASE $case gone=$gone onScreen=${onScreen}ms playing=${onPlayer { it.isPlaying }} pos=${onPlayer { it.currentPosition }}")
        assertTrue("$case: the resume notice is still on screen after ${onScreen}ms · ${FirstRun.onScreen(rule).take(300)}", gone)
        // And it stays gone.
        pause(3_000)
        assertTrue("$case: the resume notice came back", !has("video_resume_pill"))
        return onScreen
    }

    @Test fun a_noticeLeavesWhilePlaying() {
        watchTo9sAndClose()
        openClip()
        noticeGoesAway("playing")
        log("RPILL_RESULT PASS a")
    }

    @Test fun b_noticeLeavesWhenPausedAndControlsToggle() {
        watchTo9sAndClose()
        openClip()
        noticeGoesAway("paused") {
            rule.runOnUiThread { PlaybackSession.playerForTest?.playWhenReady = false }
            repeat(3) { runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performClick() }; pause(700) }
        }
        log("RPILL_RESULT PASS b")
    }

    @Test fun c_noticeLeavesAfterFloatingAndBack() {
        watchTo9sAndClose()
        openClip()
        wait("resume notice shows", 15_000) { has("video_resume_pill") }
        // On a remote (TV) Back first hides the controls and leaves full screen (PlayerBackRule.step); keep pressing
        // like a person would until the player floats.
        repeat(4) { if (!has("video_floating_player")) { back(); pause(900) } }
        wait("floating player", 10_000) { has("video_floating_player") }
        pause(1_500)
        runCatching { rule.onAllNodesWithTag("video_floating_player", true)[0].performClick() }
        waitFor(10_000) { has("video_player_root") && !has("video_floating_player") }
        if (has("video_resume_pill")) noticeGoesAway("reopened") else log("RPILL_CASE reopened no notice")
        pause(GONE_MS)
        assertTrue("reopened: the resume notice is on screen for good", !has("video_resume_pill"))
        log("RPILL_RESULT PASS c")
    }

    companion object {
        const val NAME = "yumeiro_test_clip.mp4"
        /** The notice is meant to last about 6 s; 9 s allows for a slow emulator. */
        const val GONE_MS = 9_000L
    }
}
