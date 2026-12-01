/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * BUG-1 regression (docs/proposals/FEATURE-BUG-1-watch-progress.md): play, seek, process dies,
 * reopen from Home → Jump back in.
 *
 * Phase a (`-e phase a`): opens the 12 s test clip from Videos → Device, plays it, pauses, seeks to
 * 8 s while paused, then kills its own process without any lifecycle callback (no ON_STOP, no
 * dispose), like the system killing a backgrounded app. Before the fix nothing was saved here: the
 * only saves were a 5 s tick while playing, ON_STOP and dispose (D3).
 * Phase b (`-e phase b`, a new process): Home → "Video · last watched" must open the clip at ≥ 7 s.
 * `scripts/device-check.sh` runs both phases.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class ResumeAcrossProcessDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val phase: String? get() = InstrumentationRegistry.getArguments().getString("phase")

    private fun log(s: String) = Log.i("YuResume", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    /** FINAL-32 (run 44662863280, tv-api24): on TV the Continue row sits below the setup card and Spaces,
     *  so the lazy list has not composed it. Scroll to it, as a user does (same as HomeNavigationDeviceTest). */
    private fun scrollToContinue() {
        if (!has("home_continue_card") && !has("home_continue_video")) runCatching {
            rule.onNodeWithTag("home_list", true).performScrollToKey("continue_row"); rule.waitForIdle()
        }
    }
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("resume_fail_${what.replace(' ', '_')}")
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun pause(ms: Long) { val until = System.currentTimeMillis() + ms; runCatching { rule.waitUntil(ms + 2_000) { System.currentTimeMillis() > until } } }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }
    private val title = NAME.substringBeforeLast('.')

    private fun grant() = listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
        .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }

    @Test fun a_playSeekThenDie() {
        assumeTrue("phase a runs from scripts/device-check.sh", phase == "a")
        grant()
        TestClip.put(ctx, NAME)
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
        wait("Videos tab") { FirstRun.hasNav(rule, "nav_tab_yumix") } // TV: rail
        tap("nav_tab_yumix")
        wait("video source switch", 20_000) { has("space_tile_device_videos") || has("yumix_logo") }
        if (!has("space_tile_device_videos")) tap("yumix_logo")
        wait("device source", 15_000) { has("space_tile_device_videos") }
        tap("space_tile_device_videos")
        repeat(4) {
            if (hasText(title)) return@repeat
            if (hasText("YumeiroTest")) runCatching { rule.onAllNodesWithText("YumeiroTest", substring = true)[0].performClick() }
            else if (has("video_rescan_btn")) runCatching { tap("video_rescan_btn") }
            runCatching { rule.waitUntil(10_000) { hasText(title) || hasText("YumeiroTest") } }
        }
        wait("the clip in Videos → Device") { hasText(title) }
        FirstRun.openClip(rule, title)
        wait("first frame", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
        wait("playing past 1 s", 10_000) { (onPlayer { it.currentPosition } ?: 0) >= 1_000 }
        rule.runOnUiThread { PlaybackSession.playerForTest?.playWhenReady = false }
        pause(500)
        rule.runOnUiThread { PlaybackSession.playerForTest?.seekTo(8_000) }
        wait("seek applied", 5_000) { (onPlayer { it.currentPosition } ?: 0) in 7_900..8_500 }
        // SharedPreferences.apply() writes on a background thread; give it a moment, as the system would.
        pause(2_000)
        log("RESUME_A left=${onPlayer { it.currentPosition }} pid=${android.os.Process.myPid()} — killing the process now")
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    @Test fun b_reopenFromHomeJumpBackIn() {
        assumeTrue("phase b runs from scripts/device-check.sh", phase == "b")
        grant()
        try {
            FirstRun.toTabs(rule)
            PlaybackDiagnostics.reset("")
            // FINAL-32: the TV layout's Home tab is tv_nav_tab_home (the rail), not nav_tab_home.
            wait("Home tab") { has("nav_tab_yumix") || has("tv_nav_tab_yumix") }
            tap(if (has("nav_tab_yumix")) "nav_tab_yumix" else "tv_nav_tab_yumix")
            wait("Jump back in shows the clip", 30_000) {
                scrollToContinue()
                rule.onAllNodesWithTag("home_continue_video", true).fetchSemanticsNodes().isNotEmpty() && hasText(title)
            }
            FirstRun.shot("resume_b_home")
            // FINAL-28 (run 44660840151, api36): an extension's "… has a message · Show" card sat over the
            // Jump back in row (screenshot resume_b_home) and took the tap, so the clip never opened. That
            // card is unrelated to resume; close it, as a user would, before tapping the row.
            // FINAL-28b (run 44663619588, api36): closing one card showed the next waiting one (AppMessages keeps
            // one waiting quiet card), which took the tap again. Close each in turn (at most 5), then let the
            // exit animation finish before the tap.
            repeat(5) {
                dev.asfakul.yumeiro.ui.components.AppMessages.current.value?.takeIf { it.text.endsWith("has a message") }?.let { m ->
                    log("RESUME_B closing the unrelated card '${m.text}' over the row")
                    rule.runOnUiThread { dev.asfakul.yumeiro.ui.components.AppMessages.dismiss(m.id) }
                    rule.waitForIdle()
                }
            }
            Thread.sleep(600); rule.waitForIdle()
            tap("home_continue_video")
            wait("first frame after reopening", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
            rule.runOnUiThread { PlaybackSession.playerForTest?.playWhenReady = false }
            val pos = onPlayer { it.currentPosition } ?: 0
            log("RESUME_B reopened at ${pos}ms pid=${android.os.Process.myPid()}")
            assertTrue("resumes at ≥ 7 s after the process died (at ${pos}ms)", pos >= 7_000)
            log("RESUME_RESULT PASS pos=$pos")
        } finally {
            runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
            runCatching {
                ctx.contentResolver.query(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, arrayOf(android.provider.MediaStore.Video.Media._ID),
                    "${android.provider.MediaStore.Video.Media.DISPLAY_NAME}=?", arrayOf(NAME), null)?.use { c ->
                    if (c.moveToFirst()) TestClip.remove(ctx, android.content.ContentUris.withAppendedId(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0)), NAME)
                }
            }
        }
    }

    companion object {
        /** The androidTest asset. */
        const val NAME = "yumeiro_test_clip.mp4"
    }
}
