package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.stream.MediaKind
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.ui.screens.stream.PageStreamCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * r34 item 35: hamyra.xyz (recorded 5 Dec 2026, real page in a browser engine). After "Unlock" the page's player
 * plays an HLS master from an address with no extension (`/px/hls?t=<token>`, type application/vnd.apple.mpegurl),
 * variants at `/px/hls.m3u8?t=…`, segments at `/px/seg?t=…`. The `<video>` element reports that master address too.
 * Old code: when the element report came first, the master was kept as a plain video file and the later proof that it
 * is a playlist (page tap or byte probe) was dropped as "already seen", so the player got the wrong format.
 */
class HamyraDetectTest {
    private val master = "https://px.talkoraai.com/px/hls?t=k-gcn_TEST_TOKEN_abc"
    private val variant = "https://px.talkoraai.com/px/hls.m3u8?t=RMJy_TEST_TOKEN_720"
    private val playlist = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720\nhls.m3u8?t=RMJy\n".toByteArray()

    @Test fun elementFirstThenPageTapIsHls() {
        val cap = PageStreamCapture()
        cap.onPageMedia(master, "element")
        cap.onPageMedia(master, "hls-master")
        cap.onPageMedia(variant, "hls")
        val all = cap.all()
        assertEquals("one entry for the master, variants folded in", listOf(master), all.map { it.url })
        assertEquals(MediaKind.HLS, all[0].kind)
        val req = cap.toRequest(all[0], "https://hamyra.xyz/movies/watch/550", "Fight Club", null, null, null)
        assertEquals(StreamFormat.HLS, req.format)
    }

    @Test fun elementFirstThenProbeIsHls() {
        val cap = PageStreamCapture()
        cap.onPageMedia(master, "element")
        val c = cap.onProbed(master, mapOf("Referer" to "https://hamyra.xyz/"), "application/vnd.apple.mpegurl", playlist, null)
        assertNotNull("the probe's proof replaces the guess", c)
        assertEquals(MediaKind.HLS, cap.all().single().kind)
    }

    @Test fun pageTapFirstStaysHls() {
        val cap = PageStreamCapture()
        cap.onPageMedia(master, "hls-master")
        cap.onPageMedia(master, "element")
        assertEquals(MediaKind.HLS, cap.all().single().kind)
    }
}

/** r34 item 35: which element sources are read once; known extensions and real files are left alone. */
class HamyraElementProbeTest {
    @Test fun onlyNamelessElementSourcesAreProbedOnce() {
        val cap = PageStreamCapture()
        val master = "https://px.talkoraai.com/px/hls?t=k-gcn_TEST_TOKEN_abc"
        cap.onPageMedia(master, "element")
        org.junit.Assert.assertTrue(cap.elementProbe(master))
        org.junit.Assert.assertFalse("once per page", cap.elementProbe(master))
        cap.onPageMedia("https://cdn.example/movie.mp4", "element")
        org.junit.Assert.assertFalse("the address already decided", cap.elementProbe("https://cdn.example/movie.mp4"))
        org.junit.Assert.assertFalse("never reported", cap.elementProbe("https://cdn.example/other"))
    }

    @Test fun probedWholeFileKeepsVideo() {
        val cap = PageStreamCapture()
        val file = "https://dl.example/stream?s=abc&fn=Movie.mkv"
        cap.onPageMedia(file, "element")
        val mkv = ByteArray(2048).also { byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()).copyInto(it) }
        cap.onProbed(file, emptyMap(), "video/x-matroska", mkv, 1_500_000_000L)
        assertEquals(MediaKind.VIDEO, cap.all().single().kind)
        assertEquals(StreamFormat.PROGRESSIVE, cap.toRequest(cap.all().single(), "https://hamyra.xyz/", "M", null, null, null).format)
    }
}
