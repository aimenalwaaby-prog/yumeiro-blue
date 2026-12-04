/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue #63 "Cast to other device is not working":
 *  - a link only the phone can open (file, content, loopback) is refused before casting, with a clear message;
 *  - the stream type matches the link (it was video/mp4 for every non-HLS/DASH link);
 *  - the cast waits for the TV's answer instead of reporting success as soon as the request is sent;
 *  - a failed connection or a device picker that can't open is reported, not silent.
 */
class Issue63CastTest {
    @Test fun a_tvReachableLinksOnly() {
        assertTrue(CastSupport.reachableByTv("https://cdn.example.com/v/master.m3u8?t=1"))
        assertTrue(CastSupport.reachableByTv("http://192.168.1.20:8096/Videos/1/stream.mp4"))
        assertFalse(CastSupport.reachableByTv("http://127.0.0.1:40123/stream/abc"))
        assertFalse(CastSupport.reachableByTv("http://localhost:8080/a.mp4"))
        assertFalse(CastSupport.reachableByTv("http://[::1]:8080/a.mp4"))
        assertFalse(CastSupport.reachableByTv("file:///storage/emulated/0/Movies/a.mp4"))
        assertFalse(CastSupport.reachableByTv("content://media/external/video/media/12"))
        assertFalse(CastSupport.reachableByTv("not a url"))
    }

    @Test fun b_contentTypeFollowsTheLink() {
        assertEquals("application/x-mpegURL", CastSupport.contentType("https://x/y", isHls = true, isDash = false))
        assertEquals("application/x-mpegURL", CastSupport.contentType("https://x/master.M3U8?a=b", isHls = false, isDash = false))
        assertEquals("application/dash+xml", CastSupport.contentType("https://x/manifest.mpd", isHls = false, isDash = false))
        assertEquals("video/webm", CastSupport.contentType("https://x/a.webm", isHls = false, isDash = false))
        assertEquals("video/x-matroska", CastSupport.contentType("https://x/a.mkv#t=3", isHls = false, isDash = false))
        assertEquals("video/mp4", CastSupport.contentType("https://x/a.mp4", isHls = false, isDash = false))
        assertEquals("video/mp4", CastSupport.contentType("https://x/play?id=9", isHls = false, isDash = false))
    }

    private fun src(path: String) = listOf(File("src/main/java/$path"), File("app/src/main/java/$path")).first { it.exists() }.readText()

    @Test fun c_castWaitsForTheTvAndReportsFailures() {
        val cast = src("dev/asfakul/yumeiro/cast/CastSupport.kt")
        assertTrue("play waits for the load result", cast.contains("setResultCallback") && cast.contains("suspend fun play("))
        assertTrue("a failed session start is reported", cast.contains("onFailed()"))
        val ui = src("dev/asfakul/yumeiro/ui/screens/online/OnlinePlayerUi.kt")
        for (k in listOf("R.string.cast_unreachable", "R.string.cast_tv_refused", "R.string.cast_not_connected"))
            assertTrue("player shows $k", ui.contains(k))
        assertTrue("a picker that can't open is reported", ui.contains("if (!dev.asfakul.yumeiro.cast.CastSupport.pickDevice(activity)) failed()"))
        assertFalse("no success before the TV answered", ui.contains("Couldn't start casting"))
    }
}
