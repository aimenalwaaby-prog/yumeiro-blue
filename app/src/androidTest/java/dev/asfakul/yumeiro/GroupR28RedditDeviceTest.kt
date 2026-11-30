/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.sites.RedditProbe
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * R28 item 23: Reddit. Reddit refuses datacenter addresses (403/429 on CI and in the build sandbox), so the
 * subreddit is served by a local server with Reddit's own listing shape; a real-network check is in
 * MANUAL_TESTS.md. The local listing mixes in what a strict feed must drop: posts from other subreddits,
 * a promoted post, a comment, and a repeat of a first-page post on page two.
 * a) strict feed: only r/yumeirotest posts, page two loads on scroll, the repeat is not listed twice,
 *    refresh gives the same list (no repeats, nothing injected), a poll shows the "Open on Reddit" card.
 * b) a clip with separate audio plays with sound, both ways: the adaptive HLS stream (audio rendition) and
 *    with "file + separate audio" on (picture MP4 + Reddit's DASH_AUDIO file merged by the player).
 * Reflection only for the two hooks, so the same test compiles on the code before the change (and fails).
 */
@RunWith(AndroidJUnit4::class)
class GroupR28RedditDeviceTest : RedditDeviceBase() {
    @Test fun a_strictFeedPagesOnScrollAndRefreshesWithoutRepeats() = strictFeed()
}

/**
 * b) on its own class, so each case gets a fresh app process: as the second test in one process, a) failed inside
 * the test harness's layout pass ("multithreaded access to SnapshotStateObserver" / "performMeasureAndLayout called
 * during measure layout", runs 46254007219, 46256264809, 46257659459) while it always passed when first.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28RedditClipDeviceTest : RedditDeviceBase() {
    @Test fun b_clipWithSeparateAudioPlaysWithSoundBothWays() = clipWithAudio()
}

abstract class RedditDeviceBase {
    @get:Rule(order = 0) val hang = HangDumpRule()
    /**
     * The Reddit shortcut is set before the activity starts and cleared after it has closed. Changing it while the
     * screen was live (from the main thread in run 46251734041, from the test thread in run 46254007219) met the
     * previous test's views and failed with "multithreaded access to SnapshotStateObserver".
     */
    @get:Rule(order = 1) val shortcut = object : org.junit.rules.ExternalResource() {
        override fun before() { NavPrefs.init(InstrumentationRegistry.getInstrumentation().targetContext); NavPrefs.setShortcut(InstrumentationRegistry.getInstrumentation().targetContext, NavPrefs.Shortcut.valueOf("REDDIT"), true) }
        override fun after() { runCatching { NavPrefs.setShortcut(InstrumentationRegistry.getInstrumentation().targetContext, NavPrefs.Shortcut.valueOf("REDDIT"), false) } }
    }
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val servers = mutableListOf<mockwebserver3.MockWebServer>()
    private val listingHits = AtomicInteger()
    private val audioHits = AtomicInteger()
    private val SUB = "yumeirotest"

    private fun log(s: String) = Log.i("YuR28Reddit", s)
    private fun has(tag: String): Boolean {
        // Feed rows come from the screen's probe: polling the busy feed's semantics from the test thread made Compose
        // throw "Detected multithreaded access to SnapshotStateObserver" (runs 46238104837, 46243023202, api36).
        val row = when {
            tag == "reddit_end" -> "end"
            tag.startsWith("reddit_post_") -> tag.removePrefix("reddit_post_")
            else -> null
        }
        // The poll card too (run 46256264809, api33-lowram: "performMeasureAndLayout called during measure layout"
        // while its semantics were polled during scrolling).
        if (tag.startsWith("reddit_unsupported_")) tag.removePrefix("reddit_unsupported_").let { id ->
            return id in RedditProbe.composed && id in RedditProbe.unsupported
        }
        return if (row != null) row in RedditProbe.composed
        else rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    }
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("gr28reddit_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · player=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }

    private fun feed(): Any = Class.forName("dev.asfakul.yumeiro.online.reddit.RedditFeed").getField("INSTANCE").get(null)!!
    private fun setBase(url: String) { feed().javaClass.getMethod("setBase", String::class.java).invoke(feed(), url) }
    private fun resetPrefs() {
        val c = Class.forName("dev.asfakul.yumeiro.online.reddit.RedditPrefs")
        val o = c.getField("INSTANCE").get(null)
        c.getMethod("reset", android.content.Context::class.java).invoke(o, ctx)
        c.getMethod("add", android.content.Context::class.java, String::class.java).invoke(o, ctx, SUB)
        // Only the test subreddit, so it is the one that opens.
        @Suppress("UNCHECKED_CAST")
        val subs = (c.getMethod("getSubs").invoke(o) as kotlinx.coroutines.flow.StateFlow<List<String>>).value
        for (s in subs) if (!s.equals(SUB, true)) c.getMethod("remove", android.content.Context::class.java, String::class.java).invoke(o, ctx, s)
    }

    @Before fun setUp() {
        runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { inst.runOnMainSync { PlaybackSession.releaseNow() } }
        runCatching { setBase("https://www.reddit.com") }
        runCatching { val c = Class.forName("dev.asfakul.yumeiro.online.reddit.RedditPrefs"); c.getMethod("reset", android.content.Context::class.java).invoke(c.getField("INSTANCE").get(null), ctx) }
        servers.forEach { runCatching { it.close() } }
    }

    // region the local subreddit

    private fun post(id: String, sub: String = SUB, title: String = "Post $id", extra: JSONObject.() -> Unit = { put("is_self", true); put("selftext", "Text of $id") }) =
        JSONObject().put("kind", "t3").put("data", JSONObject().put("id", id).put("name", "t3_$id").put("subreddit", sub)
            .put("title", title).put("author", "yumeiro_test").put("permalink", "/r/$sub/comments/$id/x/").put("score", 10)
            .put("num_comments", 2).put("created_utc", 1_764_000_000.0).apply(extra))

    private fun clip(id: String, base: String) = post(id, title = "Clip $id") {
        put("is_self", false); put("domain", "v.redd.it"); put("url", "https://v.redd.it/$id")
        put("secure_media", JSONObject().put("reddit_video", JSONObject()
            .put("hls_url", "$base/reddit/HLSPlaylist.m3u8").put("fallback_url", "$base/v/$id/DASH_480.mp4?source=fallback")
            .put("dash_url", JSONObject.NULL).put("has_audio", true).put("is_gif", false)
            .put("width", 640).put("height", 360).put("duration", 30)))
    }

    private fun listing(children: List<JSONObject>, after: String?) =
        JSONObject().put("kind", "Listing").put("data", JSONObject().put("after", after ?: JSONObject.NULL).put("children", JSONArray(children))).toString()

    private fun page1(base: String) = listing(listOf(
        clip("v1", base),
        post("x1", sub = "pics", title = "From another subreddit"),
        post("ad1", title = "Promoted") { put("promoted", true); put("is_self", true) },
        JSONObject().put("kind", "t1").put("data", JSONObject().put("id", "c1").put("subreddit", SUB).put("body", "a comment")),
        post("poll1", title = "A poll") { put("is_self", false); put("poll_data", JSONObject().put("total_vote_count", 3)) },
    ) + (1..6).map { post("t$it") }, after = "t3_t6")

    private fun page2() = listing(listOf(
        post("t3"), // a repeat of page one
        post("x2", sub = "AnimeClips", title = "Injected from elsewhere"),
        post("b1"), post("b2"),
    ), after = null)

    private fun serve(): String {
        val assets = listOf("HLSPlaylist.m3u8", "p0.m3u8", "p1.m3u8", "s0_0.ts", "s0_1.ts", "s0_2.ts", "s1_0.ts", "s1_1.ts", "s1_2.ts", "s1_3.ts")
            .associate { "reddit/$it" to inst.context.assets.open("reddit/$it").use { s -> s.readBytes() } } +
            mapOf("video" to inst.context.assets.open("yt_fs_video.mp4").use { it.readBytes() }, "audio" to inst.context.assets.open("yt_fs_audio.m4a").use { it.readBytes() })
        val s = mockwebserver3.MockWebServer().also { servers += it }
        lateinit var base: String
        s.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): mockwebserver3.MockResponse {
                val path = request.url.encodedPath
                fun json(b: String) = mockwebserver3.MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(b).build()
                if (path == "/r/$SUB/hot.json") {
                    listingHits.incrementAndGet()
                    return if (request.url.queryParameter("after") == "t3_t6") json(page2()) else json(page1(base))
                }
                val key = when {
                    path.startsWith("/reddit/") -> path.removePrefix("/")
                    path.endsWith("/DASH_480.mp4") -> "video"
                    path.endsWith("/DASH_AUDIO_128.mp4") -> { audioHits.incrementAndGet(); "audio" }
                    else -> null
                }
                val b = key?.let { assets[it] } ?: return mockwebserver3.MockResponse.Builder().code(404).build()
                val type = when {
                    path.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
                    path.endsWith(".ts") -> "video/mp2t"
                    else -> "video/mp4"
                }
                val range = request.headers["Range"]?.removePrefix("bytes=")?.split('-')
                val from = range?.getOrNull(0)?.toLongOrNull() ?: 0L
                val to = range?.getOrNull(1)?.toLongOrNull() ?: (b.size - 1L)
                val part = b.copyOfRange(from.toInt(), (to + 1).toInt().coerceAtMost(b.size))
                return mockwebserver3.MockResponse.Builder().code(if (range != null) 206 else 200)
                    .addHeader("Content-Type", type).addHeader("Accept-Ranges", "bytes")
                    .apply { if (range != null) addHeader("Content-Range", "bytes $from-${from + part.size - 1}/${b.size}") }
                    .body(okio.Buffer().write(part)).build()
            }
        }
        s.start()
        base = s.url("/").toString().trimEnd('/')
        return base
    }

    // endregion

    private fun openReddit() {
        val base = serve()
        setBase(base)
        resetPrefs()
        rule.waitForIdle()
        if (dev.asfakul.yumeiro.Edition.isTv) {
            val tags = listOf("nav_shortcut_reddit", "tv_nav_shortcut_reddit")
            wait("Reddit shortcut in the bar", 15_000) { tags.any { has(it) } }
            rule.onAllNodesWithTag(tags.first { has(it) }, true)[0].performClick()
        } else {
            // A real tap on the bar's Reddit shortcut, found by its label through accessibility (computed on the main
            // thread): polling the busy Home's semantics from the test thread failed with "multithreaded access to
            // SnapshotStateObserver" (runs 46254007219, 46257659459, api36).
            val d = androidx.test.uiautomator.UiDevice.getInstance(inst)
            val b = d.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.desc(ctx.getString(R.string.reddit))), 15_000)
            assertTrue("Reddit shortcut in the bar", b != null)
            b!!.click()
        }
        wait("Reddit screen") { RedditProbe.list != null }
        wait("first post of r/$SUB") { has("reddit_post_v1") }
    }

    private fun count(): Int = RedditProbe.count

    /** Scrolls the list until [tag] is on screen; false when the list holds no such item. */
    private fun scrollTo(tag: String): Boolean {
        if (has(tag)) return true
        for (i in 0 until 200) {
            var moved = false
            rule.runOnUiThread { moved = RedditProbe.scrollTo(i) }
            rule.waitForIdle()
            if (has(tag)) return true
            if (!moved) return false // past the last item
        }
        return false
    }

    /** TV is driven by the remote: its OK key is the click action (run 46220677305, tv-api34: a touch on Refresh did nothing). */
    private fun tap(tag: String) {
        if (!dev.asfakul.yumeiro.Edition.isTv) { FirstRun.tapVisible(rule, tag); return }
        rule.waitUntil(30_000) { has(tag) }
        rule.onAllNodesWithTag(tag, true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /**
     * Refresh is tapped through accessibility (a real touch on the button found by its label): Compose computes the
     * semantics for that on the main thread. Reading them from the test thread while the feed was busy failed with
     * "multithreaded access to SnapshotStateObserver" (run 46258772527, api33-lowram, alone in its process).
     */
    private fun refresh() {
        if (dev.asfakul.yumeiro.Edition.isTv) { tap("reddit_refresh"); return }
        val d = androidx.test.uiautomator.UiDevice.getInstance(inst)
        val b = d.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.desc(ctx.getString(R.string.reddit_refresh))), 15_000)
        assertTrue("the Refresh button is on screen", b != null)
        b!!.click()
        rule.waitForIdle()
    }

    private val own1 = listOf("v1", "poll1", "t1", "t2", "t3", "t4", "t5", "t6")
    private val own2 = listOf("b1", "b2")
    private val injected = listOf("x1", "ad1", "c1", "x2")

    private fun checkStrict(phase: String) {
        for (id in own1 + own2) assertTrue("$phase: r/$SUB post $id is listed", scrollTo("reddit_post_$id"))
        for (id in injected) assertTrue("$phase: $id (not from r/$SUB, promoted or not a post) is not listed", !scrollTo("reddit_post_$id"))
        assertEquals("$phase: each post once (the page-two repeat of t3 is dropped)", own1.size + own2.size, count())
        assertTrue("$phase: the end of the subreddit is shown", scrollTo("reddit_end"))
    }

    protected fun strictFeed() {
        openReddit()
        // Page one only, unless the whole page fits on screen (a TV): its end is then in view and page two follows.
        assertTrue("page one only at first (count=${count()})", count() == own1.size || (dev.asfakul.yumeiro.Edition.isTv && count() == own1.size + own2.size))
        assertTrue("the poll shows the Open on Reddit card", scrollTo("reddit_unsupported_poll1"))
        // Scrolling near the end loads page two by itself.
        wait("page two loads on scroll") { scrollTo("reddit_post_t6"); scrollTo("reddit_post_b2") }
        FirstRun.shot("gr28reddit_a_paged")
        checkStrict("after scrolling")
        val before = listingHits.get()
        rule.runOnUiThread { RedditProbe.scrollTo(0) }; rule.waitForIdle()
        refresh()
        wait("refresh asks the subreddit again") { listingHits.get() > before && has("reddit_post_v1") }
        assertTrue("refresh starts from page one (count=${count()})", count() == own1.size || (dev.asfakul.yumeiro.Edition.isTv && count() == own1.size + own2.size))
        wait("page two again on scroll") { scrollTo("reddit_post_t6"); scrollTo("reddit_post_b2") }
        checkStrict("after refresh")
        log("GR28_REDDIT_RESULT_a PASS listing requests=${listingHits.get()}")
    }

    private fun playClip(case: String, uriPart: String) {
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread { RedditProbe.scrollTo(0) }; rule.waitForIdle()
        wait("clip v1 shown") { has("reddit_clip_v1") }
        tap("reddit_clip_v1")
        wait("$case: first frame", 90_000) { PlaybackDiagnostics.state.value.firstFrame }
        wait("$case: sound is present", 30_000) { PlaybackDiagnostics.state.value.let { it.audioTracks >= 1 && it.audioChannels > 0 } }
        var p0 = -1L; inst.runOnMainSync { p0 = PlaybackSession.playerForTest?.currentPosition ?: -1 }
        Thread.sleep(4_000)
        var p1 = -1L; inst.runOnMainSync { p1 = PlaybackSession.playerForTest?.currentPosition ?: -1 }
        val s = PlaybackDiagnostics.state.value
        FirstRun.shot("gr28reddit_b_$case")
        log("GR28_REDDIT $case uri=${s.uri} tracks=${s.audioTracks} ch=${s.audioChannels} pos $p0->$p1 err=${s.error}")
        assertTrue("$case: the player opened the $uriPart (${s.uri})", s.uri.contains(uriPart))
        assertTrue("$case: no error (${s.error})", s.error == null)
        assertTrue("$case: playback advances ($p0 -> $p1)", p1 - p0 >= 2_000)
        // Close the player the way its close button does (on TV Back may only hide the controls first).
        rule.runOnUiThread { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() }
        inst.runOnMainSync { PlaybackSession.releaseNow() }
        wait("player closed", 15_000) { !has("video_player_root") }
        wait("back on the subreddit") { has("reddit_screen") }
    }

    protected fun clipWithAudio() {
        openReddit()
        playClip("hls", "HLSPlaylist.m3u8")
        tap("reddit_settings")
        wait("Reddit settings") { has("reddit_set_direct") }
        tap("reddit_set_direct")
        tap("reddit_settings_done")
        wait("settings closed") { !has("reddit_set_direct") && has("reddit_post_v1") }
        playClip("file", "DASH_480.mp4")
        assertTrue("file + audio: Reddit's separate audio file was fetched (${audioHits.get()})", audioHits.get() >= 2)
        log("GR28_REDDIT_RESULT_b PASS audio requests=${audioHits.get()}")
    }
}
