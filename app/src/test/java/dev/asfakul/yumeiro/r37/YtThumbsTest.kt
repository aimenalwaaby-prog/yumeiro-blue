/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.ui.image.YtThumbs
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** r37 item 11: every YouTube thumbnail is asked for in full resolution first. */
class YtThumbsTest {
    @Before fun setUp() = YtThumbs.resetForTest()

    @Test fun smallThumbnailsAskForMaxresFirst() {
        for (name in listOf("default", "mqdefault", "hqdefault", "sddefault")) {
            val u = "https://i.ytimg.com/vi/dQw4w9WgXcQ/$name.jpg"
            assertEquals(listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg", u), YtThumbs.candidates(u))
        }
    }

    @Test fun signedSearchThumbnailKeepsTheOriginalAsLastTry() {
        val u = "https://i.ytimg.com/vi/abcDEF12345/hq720.jpg?sqp=-oaymwEcCNAFEJQDSFXyq4qpAw4IARUAAIhCGAFwAcABBg==&rs=AOn4CLA"
        assertEquals(listOf("https://i.ytimg.com/vi/abcDEF12345/maxresdefault.jpg", "https://i.ytimg.com/vi/abcDEF12345/hq720.jpg", u), YtThumbs.candidates(u))
        val webp = "https://i9.ytimg.com/vi_webp/abcDEF12345/mqdefault.webp"
        assertEquals("https://i.ytimg.com/vi/abcDEF12345/maxresdefault.jpg", YtThumbs.candidates(webp).first())
    }

    @Test fun shortsFramesAndMaxresStay() {
        val s = "https://i.ytimg.com/vi/abcDEF12345/oardefault.jpg?sqp=x"
        assertEquals(listOf(s), YtThumbs.candidates(s))
        val m = "https://i.ytimg.com/vi/abcDEF12345/maxresdefault.jpg"
        assertEquals(listOf(m, "https://i.ytimg.com/vi/abcDEF12345/hq720.jpg"), YtThumbs.candidates(m))
    }

    @Test fun missingMaxresIsRemembered() {
        YtThumbs.rememberNoMaxres("abcDEF12345")
        assertEquals(listOf("https://i.ytimg.com/vi/abcDEF12345/hq720.jpg", "https://i.ytimg.com/vi/abcDEF12345/mqdefault.jpg"),
            YtThumbs.candidates("https://i.ytimg.com/vi/abcDEF12345/mqdefault.jpg"))
    }

    @Test fun musicArtIsAskedForAt1080() {
        val u = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"
        assertEquals(listOf("https://lh3.googleusercontent.com/abc=w1080-h1080-l90-rj", u), YtThumbs.candidates(u))
        val big = "https://lh3.googleusercontent.com/abc=w1200-h1200-l90-rj"
        assertEquals(listOf(big), YtThumbs.candidates(big))
    }

    @Test fun otherImagesAreUntouched() {
        val u = "https://image.tmdb.org/t/p/w500/x.jpg"
        assertEquals(listOf(u), YtThumbs.candidates(u))
    }
}
