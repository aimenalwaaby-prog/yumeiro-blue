package dev.asfakul.yumeiro.stream

import dev.asfakul.yumeiro.ui.screens.stream.PageStreamCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r34 item 6: a player inside a frame (cinefreak.net's vidzer) fetches a whole MP4 from an address with no extension.
 * Old code: only the address or a page tap could name a stream, so nothing was offered.
 */
class FramePlayerProbeTest {
    private fun mp4(): ByteArray = ByteArray(2048).also { b -> "\u0000\u0000\u0000\u0018ftypisom".toByteArray(Charsets.ISO_8859_1).copyInto(b) }
    private fun seg(box: String): ByteArray = ByteArray(2048).also { b -> "\u0000\u0000\u0000\u0018$box".toByteArray(Charsets.ISO_8859_1).copyInto(b) }
    private val ticket = "https://v.vidzer.example/s/9aYG-ticket?e=1700000000"

    @Test fun rangeRequestWithoutExtensionIsProbedOnce() {
        val cap = PageStreamCapture()
        assertNull("old path: the address alone names nothing", cap.onRequest(ticket, "GET", mapOf("Range" to "bytes=0-")))
        assertTrue(cap.probeCandidate(ticket, "GET", mapOf("Range" to "bytes=0-")))
        assertFalse("never probed twice", cap.probeCandidate(ticket, "GET", mapOf("Range" to "bytes=1000-")))
        val c = cap.onProbed(ticket, mapOf("Referer" to "https://vidzer.example/"), "application/octet-stream", mp4(), 734_003_200L)
        assertNotNull(c); assertEquals(MediaKind.VIDEO, c!!.kind)
        assertEquals(listOf(ticket), cap.all().map { it.url })
    }

    @Test fun ordinaryRequestsAreNotProbed() {
        val cap = PageStreamCapture()
        assertFalse(cap.probeCandidate("https://site.example/app.js", "GET", mapOf("Range" to "bytes=0-")))
        assertFalse(cap.probeCandidate("https://site.example/api/next", "GET", mapOf("Accept" to "application/json")))
        assertFalse(cap.probeCandidate("https://site.example/x", "POST", mapOf("Range" to "bytes=0-")))
        assertFalse("the address already decides", cap.probeCandidate("https://cdn.example/a.m3u8", "GET", mapOf("Range" to "bytes=0-")))
        assertTrue(cap.probeCandidate("https://cdn.example/play/abc", "GET", mapOf("Accept" to "video/webm,video/ogg,video/*;q=0.9")))
    }

    @Test fun verdictKeepsSegmentsAndInitFilesOut() {
        assertEquals(MediaKind.HLS, PageStreamCapture.probeVerdict(null, "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nv.m3u8".toByteArray(), null)?.kind)
        assertEquals(MediaKind.DASH, PageStreamCapture.probeVerdict("text/plain", "<?xml version=\"1.0\"?><MPD xmlns=\"x\">".toByteArray(), null)?.kind)
        assertNull("fMP4 segment", PageStreamCapture.probeVerdict("video/mp4", seg("moof"), 900_000L))
        assertNull("CMAF segment", PageStreamCapture.probeVerdict("video/mp4", seg("styp"), null))
        assertNull("TS packet", PageStreamCapture.probeVerdict("video/mp2t", ByteArray(2048) { if (it % 188 == 0) 0x47 else 0 }, 2_000_000L))
        assertNull("small init file", PageStreamCapture.probeVerdict("video/mp4", mp4(), 1_400L))
        assertNull("a page", PageStreamCapture.probeVerdict("text/html", "<html>".toByteArray(), 9_000_000L))
        assertEquals(MediaKind.VIDEO, PageStreamCapture.probeVerdict("video/mp4", ByteArray(2048), 50_000_000L)?.kind)
    }
}
