/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.online.reddit.RedditFeed
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.online.reddit.RedditWeb.Sort
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r33 item 33: Reddit's Atom feeds read in the app — addresses for every sort/range/search, and the parser. */
@RunWith(RobolectricTestRunner::class)
class GroupR33RedditTest {
    @After fun tearDown() { RedditWeb.base = RedditWeb.SITE }

    @Test fun feedAddresses() {
        val subs = listOf("anime", "AnimeClips", "manga")
        assertEquals("https://www.reddit.com/r/anime+AnimeClips+manga/.rss", RedditFeed.feedUrl(subs, Sort.HOT))
        assertEquals("https://www.reddit.com/r/anime+AnimeClips+manga/new/.rss", RedditFeed.feedUrl(subs, Sort.NEW))
        assertEquals("https://www.reddit.com/r/anime/top/.rss?t=week", RedditFeed.feedUrl(listOf("anime"), Sort.TOP, RedditFeed.Time.WEEK))
        assertEquals("https://www.reddit.com/r/anime/rising/.rss", RedditFeed.feedUrl(listOf("anime"), Sort.RISING))
        assertEquals("no saved subs: Popular = the front page feed (r37 item 20)", "https://www.reddit.com/.rss", RedditFeed.feedUrl(emptyList(), Sort.HOT))
        RedditWeb.base = "http://127.0.0.1:5000"
        assertEquals("http://127.0.0.1:5000/r/x1/.rss", RedditFeed.feedUrl(listOf("x1"), Sort.HOT))
    }

    @Test fun searchAddressesAndSubNames() {
        assertNull(RedditFeed.searchUrl("  ", Sort.HOT))
        assertEquals("https://www.reddit.com/search.rss?q=one+piece+%26+co&sort=hot", RedditFeed.searchUrl("one piece & co", Sort.HOT))
        assertEquals("https://www.reddit.com/search.rss?q=frieren&sort=top&t=month", RedditFeed.searchUrl("frieren", Sort.TOP, RedditFeed.Time.MONTH))
        assertEquals("manga", RedditFeed.subOf("r/manga"))
        assertEquals("manga", RedditFeed.subOf("https://www.reddit.com/r/manga/"))
        assertNull("a word is a search", RedditFeed.subOf("manga"))
    }

    private val sample = """<?xml version="1.0" encoding="UTF-8"?><feed xmlns="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/">
<category term="anime" label="r/anime"/><updated>2026-12-04T05:00:00+00:00</updated><id>/r/anime/.rss</id><title>anime</title>
<entry><author><name>/u/alice</name><uri>https://www.reddit.com/user/alice</uri></author><category term="anime" label="r/anime"/>
<content type="html">&lt;!-- SC_OFF --&gt;&lt;div class=&quot;md&quot;&gt;&lt;p&gt;Episode &amp;amp; discussion &lt;b&gt;thread&lt;/b&gt;&lt;/p&gt;&lt;/div&gt;&lt;!-- SC_ON --&gt; &amp;#32; submitted by &lt;a href=&quot;https://www.reddit.com/user/alice&quot;&gt; /u/alice &lt;/a&gt; &lt;br/&gt; &lt;span&gt;&lt;a href=&quot;https://www.reddit.com/r/anime/comments/1abc/ep/&quot;&gt;[link]&lt;/a&gt;&lt;/span&gt;</content>
<id>t3_1abc</id><link href="https://www.reddit.com/r/anime/comments/1abc/ep/"/><updated>2026-12-04T04:00:00+00:00</updated><published>2026-12-04T03:00:00+00:00</published><title>Frieren &amp;amp; friends - Episode 5</title></entry>
<entry><author><name>/u/bob</name></author><category term="AnimeClips" label="r/AnimeClips"/>
<media:thumbnail url="https://b.thumbs.redditmedia.com/x.jpg"/>
<content type="html">&lt;table&gt;&lt;tr&gt;&lt;td&gt;&lt;a href=&quot;https://v.redd.it/abc&quot;&gt;[link]&lt;/a&gt;&lt;/td&gt;&lt;/tr&gt;&lt;/table&gt;</content>
<id>t3_2def</id><link href="https://www.reddit.com/r/AnimeClips/comments/2def/clip/"/><updated>2026-12-04T04:30:00+00:00</updated><title>A clip</title></entry>
<entry><id>t3_3bad</id><title></title></entry>
</feed>"""

    @Test fun parsesRedditAtom() {
        val p = RedditFeed.parse(sample)
        assertEquals("an entry without a title is skipped", 2, p.size)
        val a = p[0]
        assertEquals("t3_1abc", a.id); assertEquals("alice", a.author); assertEquals("anime", a.sub)
        assertEquals("Frieren &amp; friends - Episode 5".replace("&amp;", "&"), a.title)
        assertEquals("https://www.reddit.com/r/anime/comments/1abc/ep/", a.permalink)
        assertTrue("self text is the snippet: ${a.snippet}", a.snippet.startsWith("Episode &") && a.snippet.contains("thread"))
        assertNull("a self post links to its own comments: no outside link", a.link)
        assertEquals(java.time.OffsetDateTime.parse("2026-12-04T03:00:00+00:00").toInstant().toEpochMilli(), a.published)
        val b = p[1]
        assertEquals("https://b.thumbs.redditmedia.com/x.jpg", b.thumb); assertEquals("https://v.redd.it/abc", b.link)
        assertEquals("no published: updated is used", java.time.OffsetDateTime.parse("2026-12-04T04:30:00+00:00").toInstant().toEpochMilli(), b.published)
    }

    @Test fun ages() {
        val now = 10L * 365 * 24 * 3600_000
        assertEquals("5m", RedditFeed.age(now - 5 * 60_000, now))
        assertEquals("3h", RedditFeed.age(now - 3 * 3600_000, now))
        assertEquals("2d", RedditFeed.age(now - 2 * 24 * 3600_000, now))
        assertEquals("", RedditFeed.age(0, now))
    }
}
