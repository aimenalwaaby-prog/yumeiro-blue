/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.update.UpdateManager
import dev.asfakul.yumeiro.update.UpdateNotifier
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Item 50 on a real phone emulator: a real tap in the system shade (SystemUI sends the intent), with Yumeiro in the
 * background (Home), must open what the notification is about.
 *  a the update's download progress (posted by UpdateNotifier.notifyProgress, the same call the download makes):
 *    the update window comes back.
 *  b the playing video's notification, the player minimized: the player comes back full screen.
 * Log tag YuR40Tap; "R40T_RESULT_<x> PASS".
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR40NotifyTapDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext.applicationContext
    private val device get() = UiDevice.getInstance(ins)
    private fun log(s: String) = Log.i("YuR40Tap", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private var server: MockWebServer? = null

    @Before fun setUp() {
        assumeFalse("TV has no notification shade", Edition.isTv)
        if (Build.VERSION.SDK_INT >= 33) ins.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { UpdateNotifier.cancel(ctx) }
        runCatching { rule.runOnUiThread { UpdateManager.get(ctx).dismissDialog() } }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        restore?.invoke(); restore = null
        runCatching { server?.close() }
        runCatching { device.pressBack() }
    }

    /** Opens the shade and taps the entry showing [text], as a person does. */
    private var restore: (() -> Unit)? = null

    private fun tapInShade(text: String) {
        device.openNotification()
        val n = device.wait(Until.findObject(By.textContains(text)), 15_000)
        if (n == null) FirstRun.shot("r40t_shade_${text.take(12).replace(' ', '_')}")
        assertTrue("\"$text\" not visible in the shade", n != null)
        n!!.click()
        device.waitForIdle()
    }

    private fun waitTrue(ms: Long, ok: () -> Boolean): Boolean = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)

    @Test fun a_updateProgressTapReopensTheUpdateWindow() {
        val manager = UpdateManager.get(ctx)
        rule.runOnUiThread { manager.dismissDialog() }
        assertTrue("window closed before", !manager.dialogVisible.value)
        UpdateNotifier.notifyProgress(ctx, "v9.9.9-r40", 30L, 100L, waiting = false)
        device.pressHome(); Thread.sleep(1_500)
        tapInShade("Yumeiro v9.9.9-r40")
        val back = waitTrue(15_000) { manager.dialogVisible.value && device.currentPackageName == ctx.packageName }
        log("update tap: visible=${manager.dialogVisible.value} pkg=${device.currentPackageName}"); FirstRun.shot("r40t_a_update")
        assertTrue("tapping the update's progress did not bring the update window back", back)
        log("R40T_RESULT_A PASS")
    }

    @Test fun b_videoNotificationTapBringsThePlayerBack() {
        val clip = ins.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        val s = MockWebServer().also { server = it }
        s.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse.Builder().addHeader("Content-Type", "video/mp4").body(Buffer().write(clip)).build()
        }
        s.start()
        val title = "R40 notification clip"
        // The video's notification exists with background play on (off by default, the player pauses on Home); PiP
        // off so Home leaves the app instead of shrinking it to a picture-in-picture window.
        dev.asfakul.yumeiro.player.PlayerSettings.init(ctx)
        val bg = dev.asfakul.yumeiro.player.PlayerSettings.backgroundPlay.value; val pip = dev.asfakul.yumeiro.player.PlayerSettings.autoPip.value
        restore = { dev.asfakul.yumeiro.player.PlayerSettings.setBackgroundPlay(ctx, bg); dev.asfakul.yumeiro.player.PlayerSettings.setAutoPip(ctx, pip) }
        dev.asfakul.yumeiro.player.PlayerSettings.setBackgroundPlay(ctx, true); dev.asfakul.yumeiro.player.PlayerSettings.setAutoPip(ctx, false)
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread { IncomingMedia.open(ctx, StreamRequest(url = s.url("/c.mp4").toString(), title = title)) }
        // The player is read on the main thread only (ExoPlayer); the first frame is the playback's own signal.
        val opened = waitTrue(60_000) { PlaybackDiagnostics.state.value.firstFrame && has("video_player_root") }
        assertTrue("player opens: ${PlaybackDiagnostics.state.value}", opened)
        // Opening Downloads moves a playing video to the floating player (the app's own minimize).
        rule.runOnUiThread { dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav.open() }
        assertTrue("minimized", waitTrue(10_000) { has("video_floating_player") })
        device.pressHome(); Thread.sleep(1_500)
        tapInShade(title)
        val full = waitTrue(15_000) { device.currentPackageName == ctx.packageName && !has("video_floating_player") && has("video_player_root") }
        log("video tap: full=$full floating=${has("video_floating_player")} pkg=${device.currentPackageName}"); FirstRun.shot("r40t_b_video")
        assertTrue("tapping the playing notification did not bring the player back", full)
        log("R40T_RESULT_B PASS")
    }
}
