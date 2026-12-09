/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.stream.StreamRepository
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r34 item 2 on a real device: the player's More → "Open in…" hand-off to another app (VLC, mpv, MX, a browser).
 *
 *  a) a downloaded file goes out as a content:// link the other app can actually read (file:// links are refused
 *     by other apps since Android 7);
 *  b) a website video whose link was resolved to a different stream URL goes out WITH the Referer the server
 *     needs. Before, the hand-off looked the request up under the resolved URL, found nothing and sent the bare
 *     link, so VLC got "403" from the server.
 *
 * The other app is the system chooser ("Another app"); the test catches the chooser and reads what it was given.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34OpenInDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private lateinit var clip: ByteArray
    private var monitor: Instrumentation.ActivityMonitor? = null
    @Volatile private var caught: Intent? = null
    private fun log(s: String) = Log.i(TAG, s)

    @Before fun setUp() {
        // Open in (other apps) is a phone feature: the TV player has no Open in button by design since r34 item 2.
        org.junit.Assume.assumeFalse("Open in is phones only (the TV player passes no Open in action)", Edition.isTv)
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                // Like the hosts behind website videos: the stream is refused without the page as Referer.
                if (request.url.encodedPath != "/media/v.mp4") return MockResponse.Builder().code(404).build()
                if (request.headers["Referer"] != "$base/page") return MockResponse.Builder().code(403).build()
                return MockResponse.Builder().addHeader("Content-Type", "video/mp4").body(Buffer().write(clip)).build()
            }
        }
        server.start()
        base = "http://${server.hostName}:${server.port}"
        PlaybackDiagnostics.reset("")
        // The chooser is caught and answered "cancelled": nothing else starts.
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                caught = intent
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }.also { inst.addMonitor(it) }
    }

    @After fun tearDown() {
        monitor?.let { inst.removeMonitor(it) }
        rule.runOnUiThread { runCatching { vm().closeVideoPlayer() } }
        runCatching { server.close() }
    }

    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    private fun play(item: VideoItem) {
        rule.runOnUiThread { vm().playVideo(item) }
        rule.waitUntil(60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.waitUntil(10_000) { has("video_player_root") }
        Thread.sleep(1_000)
    }

    /** More → Open in… → Another app, through the player's own buttons. Returns the intent the chooser got. */
    private fun openInAnotherApp(): Intent {
        if (!has("video_more_btn") && !has("video_open_in_btn")) {
            rule.onNodeWithTag("video_player_root", true).performClick()
            rule.waitUntil(10_000) { has("video_more_btn") || has("video_open_in_btn") }
        }
        // r37 item 21: full screen has Open in on the row under the seek bar; the docked player keeps More.
        if (has("video_open_in_btn")) rule.onNodeWithTag("video_open_in_btn", true).performClick() else {
            rule.onNodeWithTag("video_more_btn", true).performClick()
            rule.waitUntil(10_000) { has("video_open_in_menu") }
            rule.onNodeWithTag("video_open_in_menu", true).performClick()
        }
        rule.waitUntil(10_000) { has("open_in_chooser") }
        rule.onNodeWithTag("open_in_chooser", true).performClick()
        val until = System.currentTimeMillis() + 10_000L
        while (caught == null && System.currentTimeMillis() < until) Thread.sleep(100)
        val chooser = requireNotNull(caught) { "the chooser never opened" }
        return requireNotNull(androidx.core.content.IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)) { "chooser without a target intent" }
    }

    @Test fun a_downloadedFileGoesOutAsAReadableContentLink() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Downloads").apply { mkdirs() }
        val f = File(dir, "r34_openin_${System.currentTimeMillis()}.mp4").apply { writeBytes(clip) }
        try {
            play(VideoItem(id = "r34-openin-a", title = "Open in test", durationMs = 10_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L))
            val target = openInAnotherApp()
            val data = target.data
            val line = "A action=${target.action} data=$data type=${target.type} flags=0x${Integer.toHexString(target.flags)}"
            log(line)
            assertEquals(line, Intent.ACTION_VIEW, target.action)
            assertEquals("a device file must go out as content://: $line", "content", data?.scheme)
            assertTrue("no read grant: $line", target.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            val read = ctx.contentResolver.openInputStream(data!!)?.use { it.readBytes() }
            assertNotNull("the link can't be read", read)
            assertEquals("the link gives a different file", f.length(), read!!.size.toLong())
            log("A_RESULT PASS")
        } finally { f.delete() }
    }

    @Test fun b_aResolvedWebsiteVideoGoesOutWithItsReferer() {
        FirstRun.toTabs(rule)
        val opened = "$base/watch/42"
        val resolved = "$base/media/v.mp4"
        // What the website resolver does: the opened link is remembered with the stream it resolved to.
        StreamRepository.register(opened, StreamRequest(url = resolved, title = "Website video", referer = "$base/page"))
        play(VideoItem(id = "r34-openin-b", title = "Website video", durationMs = 10_000L, uri = opened, playbackPositionMs = 0L))
        val target = openInAnotherApp()
        val headers = target.getStringArrayExtra("headers")?.toList().orEmpty()
        val line = "B data=${target.data} headerKeys=${headers.filterIndexed { i, _ -> i % 2 == 0 }}"
        log(line)
        assertEquals("the other app must get the stream itself: $line", resolved, target.data?.toString())
        val at = headers.indexOf("Referer")
        assertTrue("the Referer did not go with the link (the server refuses it without): $line", at >= 0 && headers.getOrNull(at + 1) == "$base/page")
        log("B_RESULT PASS")
    }

    private companion object { const val TAG = "GR34_OPENIN" }
}
