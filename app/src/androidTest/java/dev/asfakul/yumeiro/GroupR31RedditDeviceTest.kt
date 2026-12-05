/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.screens.sites.RedditScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r31 §12 (group J) on a device, phones and TV. Reddit blocks datacenter addresses, so a local server stands in for
 * reddit.com (the real site is in MANUAL_TESTS.md, R31-J-REAL).
 *  a) the hub: search behind its icon (r31c: no Reddit mark), sort pills, Home and Popular, saved subreddits, the note. A bad name in the add
 *     sheet shows the error; a good one is saved and opens r/yumeirotest in Yumeiro's browser tab.
 *  b) the sort picked is kept and used: New opens /r/yumeirotest/new/. The page's video plays in Yumeiro's player,
 *     the tab is kept while it plays and comes back when the player closes. Close returns to the hub; removing the
 *     subreddit takes its row away.
 * RedditWeb / RedditPrefs by reflection, so the test compiles on the code before the change (and fails there).
 */
@RunWith(AndroidJUnit4::class)
class GroupR31RedditDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv = Edition.isTv
    private lateinit var server: MockWebServer
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private val SUB = "yumeirotest"

    private fun log(s: String) = Log.i("YuR31Reddit", s)
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(ms: Long = 15_000, ok: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 15_000) = waitFor(ms) { has(tag) }
    private fun click(tag: String) {
        compose.onAllNodesWithTag(tag, true).onFirst().let { n -> if (tv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick() }
        compose.waitForIdle()
    }
    /** A 1080p TV lays out less of the list: scroll to a row before looking for it. */
    private fun reach(tag: String): Boolean {
        // r31c item 17: saved subreddits are on the dock's Subreddits page, the rest on Home.
        val subs = tag.startsWith("reddit_sub_") || tag.startsWith("reddit_remove_")
        val list = if (subs) "reddit_subs_list" else "reddit_list"
        if (!has(list)) { click(if (subs) "reddit_nav_subs" else "reddit_nav_home"); waitTag(list, 5_000) }
        runCatching { compose.onNodeWithTag(list, true).performScrollToNode(hasTestTag(tag)) }
        compose.waitForIdle()
        return has(tag)
    }
    private fun fail(what: String): String { FirstRun.shot("r31reddit_fail_" + what.filter { it.isLetterOrDigit() }.take(30)); return what }

    private fun obj(name: String): Pair<Class<*>, Any> = Class.forName("dev.asfakul.yumeiro.online.reddit.$name").let { it to it.getField("INSTANCE").get(null)!! }
    private fun setBase(url: String) { val (c, o) = obj("RedditWeb"); c.getMethod("setBase", String::class.java).invoke(o, url) }
    private fun prefsReset() { val (c, o) = obj("RedditPrefs"); c.getMethod("reset", android.content.Context::class.java).invoke(o, ctx) }
    private fun savedSort(): String {
        val (c, o) = obj("RedditPrefs")
        val s = (c.getMethod("getSettings").invoke(o) as kotlinx.coroutines.flow.StateFlow<*>).value!!
        return s.javaClass.getMethod("getSort").invoke(s).toString()
    }
    @Suppress("UNCHECKED_CAST")
    private fun savedSubs(): List<String> { val (c, o) = obj("RedditPrefs"); return (c.getMethod("getSubs").invoke(o) as kotlinx.coroutines.flow.StateFlow<List<String>>).value }

    private val page = """
<!doctype html><html><head><title>r/yumeirotest</title></head>
<body style="background:#0b1416;color:#fff"><h1>r/yumeirotest</h1>
<video id="v" title="Yu clip" src="/media/clip.mp4" muted preload="auto" width="320" height="180"></video>
</body></html>
""".trimIndent()

    private val POST = "/r/yumeirotest/comments/abc123/yu_post/"
    private fun atom() = """<?xml version="1.0" encoding="UTF-8"?><feed xmlns="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/">
<entry><author><name>/u/yutester</name></author><category term="$SUB" label="r/$SUB"/><content type="html">&lt;div class=&quot;md&quot;&gt;&lt;p&gt;Yu body&lt;/p&gt;&lt;/div&gt;</content>
<id>t3_abc123</id><link href="${server.url(POST)}"/><published>2026-12-01T10:00:00+00:00</published><title>Yu post</title></entry></feed>"""

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += path
                return when {
                    // r33 item 33: Home reads Reddit's Atom feeds in the app; a post opens its page.
                    path.endsWith(".rss") -> MockResponse.Builder().addHeader("Content-Type", "application/atom+xml; charset=UTF-8").body(atom()).build()
                    path.startsWith("/r/") -> MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(page).build()
                    path.startsWith("/media/") -> MockResponse.Builder().addHeader("Content-Type", "video/mp4").body(Buffer().write(ByteArray(2048))).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        // Without the new code there is no RedditWeb: the test fails here, on purpose (fail-before).
        val base = server.url("/").toString().trimEnd('/')
        val ready = runCatching { setBase(base); true }.getOrDefault(false)
        assertTrue("no RedditWeb: Reddit still uses its own feed", ready)
        inst.runOnMainSync { WebsiteTab.close(); prefsReset() }
        IncomingMedia.consume()
        compose.setContent { CompositionLocalProvider(LocalTvMode provides tv) { MTPlayerTheme { RedditScreen(onBack = {}) } } }
        assertTrue(fail("the Reddit page did not open"), waitTag("reddit_screen"))
    }

    @After fun tearDown() {
        runCatching { inst.runOnMainSync { while (WebsiteTab.tab.value != null) WebsiteTab.close() } }
        runCatching { setBase("https://www.reddit.com") }
        runCatching { inst.runOnMainSync { prefsReset() } }
        IncomingMedia.consume()
        runCatching { server.close() }
    }

    private fun addSub() {
        click("reddit_add")
        assertTrue(fail("add sheet"), waitTag("reddit_add_input", 8_000))
        compose.onAllNodesWithTag("reddit_add_input", true).onFirst().performTextInput("not a name!")
        click("reddit_add_ok")
        assertTrue(fail("bad name error"), waitTag("reddit_add_error", 5_000))
        compose.onAllNodesWithTag("reddit_add_input", true).onFirst().let { n ->
            n.performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("r/$SUB")) }
        }
        click("reddit_add_ok")
    }

    private fun opened(path: String, what: String) {
        val tabOk = waitFor(15_000) { WebsiteTab.tab.value?.let { it.visible && it.keep.pageUrl == server.url(path).toString() } == true }
        assertTrue(fail("$what: tab=${WebsiteTab.tab.value?.keep?.pageUrl}"), tabOk)
        assertTrue(fail("$what: server saw $paths"), waitFor(15_000) { path in paths })
        assertTrue(fail("$what: browser not shown"), waitTag("page_finder_close", 10_000))
    }

    @Test fun a_hubAddSubShowsItsPosts() {
        log("R31RD_A tv=$tv")
        for (t in listOf("reddit_search_toggle", "reddit_sign_in", "reddit_add", "reddit_src_all", "reddit_src_popular")) assertTrue(fail("hub: $t"), reach(t))
        click("reddit_search_toggle")
        assertTrue(fail("search behind its icon"), waitTag("reddit_search", 5_000))
        for (i in 0..3) assertTrue(fail("sort $i"), has("reddit_sort_$i"))
        assertTrue(fail("default subs"), reach("reddit_sub_anime"))
        FirstRun.shot("r31reddit_a_hub")
        addSub()
        assertTrue("saved: ${savedSubs()}", savedSubs().any { it.equals(SUB, true) })
        // r33 item 33: the new subreddit's posts show in the app; a post opens on the site.
        assertTrue(fail("feed asked: $paths"), waitFor(15_000) { "/r/$SUB/.rss" in paths })
        assertTrue(fail("post in the app"), waitTag("reddit_post", 15_000))
        click("reddit_post")
        opened(POST, "a post opens its page")
        FirstRun.shot("r31reddit_a_site")
        click("page_finder_close")
        assertTrue(fail("close returns to the hub"), waitFor(10_000) { WebsiteTab.tab.value == null && has("reddit_screen") && !has("page_finder_close") })
        assertTrue(fail("row for the new sub"), reach("reddit_sub_$SUB"))
        log("R31RD_RESULT_A PASS")
    }

    @Test fun b_sortIsKeptVideoPlaysInYumeiroAndTabComesBack() {
        log("R31RD_B tv=$tv")
        inst.runOnMainSync { val (c, o) = obj("RedditPrefs"); c.getMethod("add", android.content.Context::class.java, String::class.java).invoke(o, ctx, SUB) }
        if (!has("reddit_list")) click("reddit_nav_home")
        click("reddit_search_toggle") // r34 item 14: the order is behind the Search icon
        assertTrue(fail("order behind Search"), waitTag("reddit_sort_1", 5_000))
        click("reddit_sort_1")
        assertTrue("sort saved: ${savedSort()}", waitFor(5_000) { savedSort() == "NEW" })
        assertTrue(fail("row"), reach("reddit_sub_$SUB"))
        click("reddit_sub_$SUB")
        assertTrue(fail("the sub's feed in New: $paths"), waitFor(15_000) { "/r/$SUB/new/.rss" in paths })
        assertTrue(fail("post in the app"), waitTag("reddit_post", 15_000))
        click("reddit_post")
        opened(POST, "a post opens its page")
        assertTrue(fail("the page's video is listed"), waitTag("page_finder_stream", 25_000))
        compose.onAllNodesWithTag("page_finder_stream", true).onFirst().let { n -> if (tv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick() }
        assertTrue(fail("plays in Yumeiro: ${IncomingMedia.pending.value?.uri}"), waitFor(15_000) { IncomingMedia.pending.value?.uri?.endsWith("/media/clip.mp4") == true })
        assertTrue(fail("tab kept while playing"), waitFor(10_000) { WebsiteTab.tab.value?.visible == false })
        IncomingMedia.consume()
        inst.runOnMainSync { WebsiteTab.onPlayerClosed() }
        assertTrue(fail("page back after the player"), waitFor(10_000) { WebsiteTab.tab.value?.visible == true && has("page_finder_close") })
        click("page_finder_close")
        assertTrue(fail("hub again"), waitFor(10_000) { WebsiteTab.tab.value == null && has("reddit_screen") })
        assertTrue(fail("row before remove"), reach("reddit_remove_$SUB"))
        click("reddit_remove_$SUB")
        assertTrue(fail("row removed"), waitFor(5_000) { !has("reddit_sub_$SUB") })
        assertEquals("saved subs after remove", false, savedSubs().any { it.equals(SUB, true) })
        log("R31RD_RESULT_B PASS")
    }
}
