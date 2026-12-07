/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.online.reddit.RedditBrowserFeed
import dev.asfakul.yumeiro.online.reddit.RedditFeed
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.online.reddit.RedditWeb.Sort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r37 item 20: Reddit's default view never asks the dead r/popular feed, and a refused feed has a browser fallback. */
class RedditLoadTest {
    @Test fun popularIsTheFrontPageFeed() {
        assertEquals("https://www.reddit.com/.rss", RedditFeed.feedUrl(emptyList(), Sort.HOT))
        assertEquals("https://www.reddit.com/.rss", RedditFeed.feedUrl(listOf("popular"), Sort.HOT))
        assertEquals("https://www.reddit.com/new/.rss", RedditFeed.feedUrl(listOf("popular"), Sort.NEW))
        assertEquals("https://www.reddit.com/top/.rss?t=week", RedditFeed.feedUrl(emptyList(), Sort.TOP, RedditFeed.Time.WEEK))
        assertEquals("https://www.reddit.com/r/anime+manga/.rss", RedditFeed.feedUrl(listOf("anime", "r/manga"), Sort.HOT))
    }

    @Test fun oldRedditStaysTheSecondHost() {
        val url = RedditFeed.feedUrl(emptyList(), Sort.HOT)
        assertEquals(listOf(url, "https://old.reddit.com/.rss"), RedditFeed.hostsFor(url))
    }

    @Test fun browserFallbackOnlyLoadsReddit() {
        assertTrue(RedditBrowserFeed.allowed("https://www.reddit.com/.rss"))
        assertTrue(RedditBrowserFeed.allowed("https://old.reddit.com/r/anime/.rss"))
        assertFalse(RedditBrowserFeed.allowed("https://evil.example/reddit.com/.rss"))
        assertFalse(RedditBrowserFeed.allowed("https://notreddit.com/.rss"))
        assertFalse(RedditBrowserFeed.allowed("file:///sdcard/x"))
        assertEquals(RedditWeb.SITE, RedditWeb.base)
    }
}
