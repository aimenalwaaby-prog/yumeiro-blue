/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.ui.screens.youtube.ShortsWindow
import dev.asfakul.yumeiro.youtube.YouTubeStreams
import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream

/**
 * r36 A2 (issue #74-4): Shorts always played in low quality. A quality such as 720p means the short side of the picture;
 * Shorts are portrait, so filtering by `height <= 720` picked a 404×720 stream (360p class) instead of 720×1280.
 */
class ShortsQualityTest {
    private fun stream(itag: Int, w: Int, h: Int): VideoStream {
        val item = ItagItem.getItag(itag).also { it.codec = "avc1.640028"; it.width = w; it.height = h; it.fps = 30 }
        return VideoStream.Builder().setId("$itag-$w").setContent("https://example.invalid/$itag/$w", true)
            .setMediaFormat(MediaFormat.MPEG_4).setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setIsVideoOnly(true).setResolution("${minOf(w, h)}p").setItagItem(item).build()
    }

    private val portrait = listOf(stream(137, 1080, 1920), stream(136, 720, 1280), stream(135, 480, 854), stream(134, 360, 640), stream(133, 240, 426))
    private val landscape = listOf(stream(137, 1920, 1080), stream(136, 1280, 720), stream(135, 854, 480))

    @Test fun portraitAt720IsTheReal720pStream() {
        val pick = YouTubeStreams.withinQuality(portrait, 720)
        assertEquals(listOf(720 to 1280, 480 to 854, 360 to 640, 240 to 426), pick.map { it.width to it.height })
    }

    @Test fun portraitAt1080KeepsFullHd() {
        assertEquals(1080 to 1920, YouTubeStreams.withinQuality(portrait, 1080).maxByOrNull { YouTubeStreams.qualityLine(it) }?.let { it.width to it.height })
    }

    @Test fun landscapeIsUnchanged() {
        assertEquals(listOf(1280 to 720, 854 to 480), YouTubeStreams.withinQuality(landscape, 720).map { it.width to it.height })
    }

    @Test fun shortsFollowTheDefaultQuality() {
        assertEquals(1080, ShortsWindow.maxQuality(lowEnd = false, default = 1080))
        assertEquals(1440, ShortsWindow.maxQuality(lowEnd = false, default = 1440))
        assertEquals(720, ShortsWindow.maxQuality(lowEnd = true, default = 1080))
        assertEquals(480, ShortsWindow.maxQuality(lowEnd = true, default = 480))
    }
}
