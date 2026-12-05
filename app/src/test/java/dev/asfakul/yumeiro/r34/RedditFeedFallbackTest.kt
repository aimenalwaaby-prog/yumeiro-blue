/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.online.reddit.RedditFeed
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r34 item 14: a feed refused by www.reddit.com is read from old.reddit.com; the agent carries no bot suffix. */
@RunWith(RobolectricTestRunner::class)
class RedditFeedFallbackTest {
    private val www = MockWebServer().also { it.start() }
    private val old = MockWebServer().also { it.start() }
    private val client = OkHttpClient()

    @After fun tearDown() {
        RedditWeb.base = RedditWeb.SITE; RedditFeed.oldSite = RedditFeed.OLD_SITE; RedditFeed.forget()
        www.close(); old.close()
    }

    private val feed = """<?xml version="1.0" encoding="UTF-8"?><feed xmlns="http://www.w3.org/2005/Atom">
        <entry><id>t3_abc</id><title>Hello</title><link href="https://www.reddit.com/r/anime/comments/abc/hello/"/>
        <category term="anime"/><published>2026-12-01T10:00:00+00:00</published><content>x</content></entry></feed>"""

    private fun point() {
        RedditWeb.base = www.url("/").toString().trimEnd('/')
        RedditFeed.oldSite = old.url("/").toString().trimEnd('/')
    }

    @Test fun refusedFeedIsReadFromOldReddit() {
        point()
        www.enqueue(MockResponse.Builder().code(403).body("blocked").build())
        old.enqueue(MockResponse.Builder().body(feed).build())
        val posts = RedditFeed.load(client, RedditFeed.feedUrl(listOf("anime"), RedditWeb.Sort.NEW))
        assertEquals(listOf("t3_abc"), posts.map { it.id })
        assertEquals("/r/anime/new/.rss", old.takeRequest().target)
    }

    @Test fun feedWithEntriesUnder404IsUsed() {
        point()
        www.enqueue(MockResponse.Builder().code(404).body(feed).build())
        assertEquals(1, RedditFeed.load(client, RedditFeed.feedUrl(listOf("anime"), RedditWeb.Sort.HOT)).size)
    }

    @Test fun agentHasNoAppSuffix() {
        point()
        www.enqueue(MockResponse.Builder().body(feed).build())
        RedditFeed.load(client, RedditFeed.feedUrl(listOf("anime"), RedditWeb.Sort.HOT))
        assertFalse(www.takeRequest().headers["User-Agent"].orEmpty().contains("Yumeiro"))
    }

    @Test fun rateLimitWaitIsBounded() {
        assertEquals(1_000, RedditFeed.waitMs(null, "0.2"))
        assertEquals(2_000, RedditFeed.waitMs("2", null))
        assertEquals(3_000, RedditFeed.waitMs(null, "540"))
    }
}
