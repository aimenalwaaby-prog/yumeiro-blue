/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.stream.StreamRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * r34 item 2: "Open in" a website video. The request is registered under the opened page link and the player
 * plays the resolved URL; the hand-off must still find the Referer / User-Agent.
 */
@RunWith(RobolectricTestRunner::class)
class OpenInRulesTest {
    private val page = "https://cinefreak.example/movie/123"
    private val media = "https://cdn.example/v/123.m3u8"
    private val req = StreamRequest(url = media, userAgent = "UA", referer = page, pageUrl = page)
    private val registry = mapOf(page to req)

    @Test fun findsTheRequestByTheOpenedLink() {
        assertEquals(req, OpenIn.request(page, media, registry::get))
        val h = OpenIn.headers(OpenIn.request(page, media, registry::get))
        assertEquals("UA", h["User-Agent"])
        assertEquals(page, h["Referer"])
    }

    @Test fun oldLookupByPlayingUrlMissed() {
        // The bug: before r34 the hand-off asked only for the playing URL.
        assertNull(registry[media])
    }

    @Test fun browserGetsThePageNotTheBareVideo() {
        assertEquals(page, OpenIn.browserUrl(page, req))
        assertEquals(media, OpenIn.browserUrl("file:///x.mp4", StreamRequest(url = media)))
        assertNull(OpenIn.browserUrl("http://127.0.0.1:8080/tg/1", StreamRequest(url = "http://127.0.0.1:8080/tg/1")))
        assertNull(OpenIn.browserUrl("content://x/1", null))
    }
}
