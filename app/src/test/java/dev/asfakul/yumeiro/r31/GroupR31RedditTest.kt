/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.online.reddit.RedditWeb.Sort
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r31 §12 (group J): the addresses the Reddit page opens, and what it keeps. */
@RunWith(RobolectricTestRunner::class)
class GroupR31RedditTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @After fun tearDown() { RedditWeb.base = RedditWeb.SITE; RedditPrefs.reset(ctx) }

    @Test fun namesInAnyForm() {
        for (s in listOf("anime", "r/anime", "/r/anime/", "R/anime", " r/anime ", "https://www.reddit.com/r/anime/hot/", "old.reddit.com/r/anime?x=1", "https://m.reddit.com/r/anime"))
            assertEquals(s, "anime", RedditWeb.nameOf(s))
        assertEquals("AnimeClips", RedditWeb.nameOf("r/AnimeClips"))
        for (s in listOf("", "r/", "a", "not a name!", "r/_x", "https://example.com", "r/" + "a".repeat(22))) assertNull(s, RedditWeb.nameOf(s))
    }

    @Test fun addresses() {
        assertEquals("https://www.reddit.com/r/anime/hot/", RedditWeb.subUrl("anime", Sort.HOT))
        assertEquals("https://www.reddit.com/r/anime/rising/", RedditWeb.subUrl("anime", Sort.RISING))
        assertEquals("https://www.reddit.com/r/popular/top/", RedditWeb.popularUrl(Sort.TOP))
        assertEquals("https://www.reddit.com/", RedditWeb.homeUrl())
        assertEquals("https://www.reddit.com/login/", RedditWeb.loginUrl())
        RedditWeb.base = "http://127.0.0.1:5000/"
        assertEquals("a test server replaces the site", "http://127.0.0.1:5000/r/x1/new/", RedditWeb.subUrl("x1", Sort.NEW))
    }

    @Test fun search() {
        assertNull(RedditWeb.searchUrl("  ", Sort.HOT))
        assertEquals("r/name opens the subreddit", "https://www.reddit.com/r/manga/new/", RedditWeb.searchUrl("r/manga", Sort.NEW))
        assertEquals("https://www.reddit.com/r/manga/hot/", RedditWeb.searchUrl("https://www.reddit.com/r/manga/", Sort.HOT))
        assertEquals("https://www.reddit.com/search/?q=one+piece+%26+co", RedditWeb.searchUrl("one piece & co", Sort.HOT))
        assertEquals("a word is a search, not a sub", "https://www.reddit.com/search/?q=anime", RedditWeb.searchUrl("anime", Sort.HOT))
    }

    @Test fun isReddit() {
        for (u in listOf("https://www.reddit.com/r/anime/", "https://old.reddit.com/", "https://reddit.com/login/")) assertTrue(u, RedditWeb.isReddit(u))
        for (u in listOf("https://notreddit.com/", "https://reddit.com.evil.io/", "https://example.com/?u=reddit.com", "not a url", "")) assertFalse(u, RedditWeb.isReddit(u))
        RedditWeb.base = "http://127.0.0.1:5000"
        assertTrue("the test server counts", RedditWeb.isReddit("http://127.0.0.1:5000/r/x/hot/"))
    }

    @Test fun prefsKeepSubsAndSort() {
        RedditPrefs.reset(ctx)
        assertEquals(RedditPrefs.DEFAULT_SUBS, RedditPrefs.subs.value)
        assertEquals("a saved sub keeps its saved name", "movies", RedditPrefs.add(ctx, "r/Movies"))
        assertEquals("no duplicates", RedditPrefs.DEFAULT_SUBS.size, RedditPrefs.subs.value.size)
        assertNull(RedditPrefs.add(ctx, "bad name"))
        assertEquals("yumeirotest", RedditPrefs.add(ctx, "https://www.reddit.com/r/yumeirotest/"))
        RedditPrefs.remove(ctx, "ANIME")
        RedditPrefs.update(ctx, RedditPrefs.settings.value.copy(sort = Sort.TOP))
        // Read back from storage, as on the next start.
        val subs = RedditPrefs.subs.value
        val f = RedditPrefs::class.java.getDeclaredField("loaded").apply { isAccessible = true }
        f.setBoolean(RedditPrefs, false); RedditPrefs.load(ctx)
        assertEquals(subs, RedditPrefs.subs.value)
        assertFalse(RedditPrefs.subs.value.any { it.equals("anime", true) })
        assertTrue(RedditPrefs.subs.value.contains("yumeirotest"))
        assertEquals(Sort.TOP, RedditPrefs.settings.value.sort)
    }
}
