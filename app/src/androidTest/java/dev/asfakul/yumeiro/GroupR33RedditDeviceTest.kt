/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.onRoot
import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.ui.screens.sites.RedditScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r33 item 33 on a device, phones and TV. Reddit blocks datacenter addresses, so a local server stands in for
 * reddit.com and answers Reddit's Atom feeds (the real site is in MANUAL_TESTS.md).
 *  a) opening Reddit shows posts at once — the saved subreddits together — without opening the website;
 *  b) search shows its results in the app (no website tab); r/name shows that subreddit;
 *  c) Top has a time range that the feed uses; New is asked as /new/;
 *  d) an added subreddit's posts are on Reddit Home, and the combined feed includes it.
 * Log tag YuR33Reddit; R33RD_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33RedditDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv = Edition.isTv
    private lateinit var server: MockWebServer
    private val asked = Collections.synchronizedList(mutableListOf<String>())

    private fun log(s: String) = Log.i("YuR33Reddit", s)
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasLabel(t: String) = runCatching { compose.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(what: String, ms: Long = 15_000, ok: () -> Boolean) {
        val done = runCatching { compose.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_reddit_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        if (!done) {
            runCatching { compose.onRoot(useUnmergedTree = true).printToLog("YuR33Reddit") }
            // Diagnostics (TV run 47287291232): which activity is resumed, which window is on top, and whether a frame fixes it.
            runCatching {
                inst.runOnMainSync {
                    val resumed = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    log("diag resumed=${resumed.map { it.javaClass.name + " focus=" + it.hasWindowFocus() }}")
                }
                log("diag windows=${inst.uiAutomation.windows.map { "${it.type}:${it.title}:${it.isFocused}:${it.isActive}" }}")
                compose.mainClock.advanceTimeBy(2_000)
                log("diag after 2 s of frames: ok=${runCatching(ok).getOrDefault(false)}")
                val fired = java.util.concurrent.CountDownLatch(1)
                inst.runOnMainSync {
                    val a = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).firstOrNull()
                    val d = a?.window?.decorView
                    log("diag decor layoutRequested=${d?.isLayoutRequested} dirty=${d?.isDirty} shown=${d?.isShown} attached=${d?.isAttachedToWindow} w=${d?.width}")
                    android.view.Choreographer.getInstance().postFrameCallback { fired.countDown() }
                    d?.requestLayout(); d?.invalidate()
                }
                log("diag choreographer frame fired=${fired.await(2, java.util.concurrent.TimeUnit.SECONDS)}")
                Thread.sleep(1_000); compose.waitForIdle()
                log("diag after requestLayout: ok=${runCatching(ok).getOrDefault(false)}")
            }.onFailure { log("diag failed: $it") }
        }
        assertTrue("$what · asked=$asked", done)
    }
    private fun click(tag: String) {
        compose.onAllNodesWithTag(tag, true).onFirst().let { n -> if (tv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick() }
        compose.waitForIdle()
    }
    private fun askedPath(p: String) = asked.any { it == p || it.startsWith("$p?") }

    /** A feed whose post titles name the feed asked, so the test sees which feed is on screen. */
    private fun atom(label: String) = """<?xml version="1.0" encoding="UTF-8"?><feed xmlns="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/">""" +
        (1..3).joinToString("") { i ->
            """<entry><author><name>/u/yu$i</name></author><category term="anime" label="r/anime"/>""" +
                """<content type="html">&lt;div class=&quot;md&quot;&gt;&lt;p&gt;Body $i&lt;/p&gt;&lt;/div&gt;</content><id>t3_${label.hashCode().toUInt()}x$i</id>""" +
                """<link href="${server.url("/r/anime/comments/x$i/p/")}"/><published>2026-12-01T10:00:00+00:00</published><title>YuR $label $i</title></entry>"""
        } + "</feed>"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val q = request.url.encodedQuery
                asked += path + (q?.let { "?$it" } ?: "")
                return when {
                    path == "/search.rss" -> rss("search ${request.url.queryParameter("q")}")
                    path.endsWith(".rss") -> rss(path.removePrefix("/r/").substringBefore('/') + " " + (path.substringAfter('/', "").split('/').getOrNull(2)?.takeIf { it != ".rss" } ?: "hot"))
                    path.startsWith("/r/") -> MockResponse.Builder().addHeader("Content-Type", "text/html").body("<html><body>post</body></html>").build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        RedditWeb.base = server.url("/").toString().trimEnd('/')
        inst.runOnMainSync { WebsiteTab.close(); RedditPrefs.reset(ctx) }
        compose.setContent { CompositionLocalProvider(LocalTvMode provides tv) { MTPlayerTheme { RedditScreen(onBack = {}) } } }
        waitFor("the Reddit page") { has("reddit_screen") }
    }

    private fun rss(label: String) = MockResponse.Builder().addHeader("Content-Type", "application/atom+xml; charset=UTF-8").body(atom(label)).build()

    @After fun tearDown() {
        runCatching { inst.runOnMainSync { while (WebsiteTab.tab.value != null) WebsiteTab.close() } }
        RedditWeb.base = RedditWeb.SITE
        runCatching { inst.runOnMainSync { RedditPrefs.reset(ctx) } }
        runCatching { server.close() }
    }

    private val allSubs = "/r/anime+AnimeClips+manga+movies/.rss"

    @Test fun a_postsShowOnOpen() {
        waitFor("the saved subreddits' feed is asked on open") { askedPath(allSubs) }
        waitFor("posts on screen without a tap") { has("reddit_post") && hasLabel("YuR anime+AnimeClips+manga+movies hot 1") }
        assertTrue("no website opened", WebsiteTab.tab.value == null && !has("page_finder_close"))
        FirstRun.shot("r33_reddit_a_open")
        log("R33RD_RESULT_A PASS")
    }

    @Test fun b_searchStaysInTheApp() {
        waitFor("feed") { has("reddit_post") }
        click("reddit_search_toggle")
        waitFor("search box") { has("reddit_search") }
        compose.onAllNodesWithTag("reddit_search", true).onFirst().performTextInput("frieren")
        compose.onAllNodesWithTag("reddit_search", true).onFirst().performImeAction()
        compose.waitForIdle()
        waitFor("search results in the app") { has("reddit_results_head") && hasLabel("YuR search frieren 1") }
        assertTrue("search asked Reddit's search feed", asked.any { it.startsWith("/search.rss?q=frieren") })
        assertTrue("no website opened for search", WebsiteTab.tab.value == null)
        FirstRun.shot("r33_reddit_b_results")
        click("reddit_results_close")
        waitFor("back to the feed") { !has("reddit_results_head") && has("reddit_src_all") }
        click("reddit_search_toggle")
        waitFor("search box again") { has("reddit_search") }
        compose.onAllNodesWithTag("reddit_search", true).onFirst().performTextInput("r/Frieren")
        compose.onAllNodesWithTag("reddit_search", true).onFirst().performImeAction()
        waitFor("r/name shows that subreddit in the app") { askedPath("/r/Frieren/.rss") && hasLabel("YuR Frieren hot 1") }
        assertTrue("no website opened for r/name", WebsiteTab.tab.value == null)
        log("R33RD_RESULT_B PASS")
    }

    @Test fun c_sortAndTimeRange() {
        waitFor("feed") { has("reddit_post") }
        // r34 item 14: the order opens with the Search icon.
        click("reddit_search_toggle")
        waitFor("order behind Search") { has("reddit_sort_1") }
        click("reddit_sort_1")
        waitFor("New feed") { askedPath("/r/anime+AnimeClips+manga+movies/new/.rss") && hasLabel("YuR anime+AnimeClips+manga+movies new 1") }
        click("reddit_sort_2")
        waitFor("Top shows its range") { has("reddit_time_week") }
        click("reddit_time_week")
        waitFor("Top this week asked") { asked.contains("/r/anime+AnimeClips+manga+movies/top/.rss?t=week") }
        FirstRun.shot("r33_reddit_c_top_week")
        click("reddit_sort_0")
        log("R33RD_RESULT_C PASS")
    }

    @Test fun d_addedSubredditOnHome() {
        waitFor("feed") { has("reddit_post") }
        click("reddit_add")
        waitFor("add sheet") { has("reddit_add_input") }
        compose.onAllNodesWithTag("reddit_add_input", true).onFirst().performTextInput("r/yumeirotest")
        click("reddit_add_ok")
        waitFor("the new subreddit's posts on Home") { askedPath("/r/yumeirotest/.rss") && hasLabel("YuR yumeirotest hot 1") && has("reddit_src_yumeirotest") }
        click("reddit_src_all")
        waitFor("the combined feed includes it") { askedPath("/r/anime+AnimeClips+manga+movies+yumeirotest/.rss") }
        FirstRun.shot("r33_reddit_d_added")
        log("R33RD_RESULT_D PASS")
    }
}
