/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.online.web.WebFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r36 B8 (issue #74, #62-8): an app downloaded in Yumeiro's browser was saved by the video downloader as
 * "….mp4" and could not be installed. A file that is not a video or audio is now a plain file: its own name,
 * extension and type (APK = application/vnd.android.package-archive), saved to Downloads by the system.
 */
class WebApkDownloadTest {
    private val apk = WebFiles.APK_MIME

    @Test fun anApkIsAFileNotAVideo() {
        assertTrue(WebFiles.isFile(apk, "app.apk", "https://x.org/get?id=1"))
        assertTrue(WebFiles.isFile("application/octet-stream", "Yumeiro-2.4.0.apk", "https://x.org/dl"))
        assertTrue(WebFiles.isFile("application/zip", "pack.zip", "https://x.org/pack.zip"))
        assertTrue(WebFiles.isFile("application/pdf", "doc", "https://x.org/doc"))
    }

    @Test fun mediaStaysWithTheVideoDownloader() {
        assertFalse(WebFiles.isFile("video/mp4", "ep1.mp4", "https://x.org/ep1.mp4"))
        assertFalse(WebFiles.isFile("application/vnd.apple.mpegurl", "index", "https://x.org/index.m3u8"))
        assertFalse(WebFiles.isFile("application/octet-stream", "movie.mkv", "https://x.org/movie.mkv"))
        assertFalse("unknown bytes with no name stay as before", WebFiles.isFile("application/octet-stream", "download", "https://x.org/dl"))
    }

    @Test fun anApkGetsTheInstallerType() {
        assertEquals(apk, WebFiles.mimeFor("application/octet-stream", "app.apk"))
        assertEquals(apk, WebFiles.mimeFor(null, "app.APK"))
        assertEquals(apk, WebFiles.mimeFor("$apk; charset=binary", "app"))
        assertEquals("application/zip", WebFiles.mimeFor("application/zip", "pack.zip"))
    }

    @Test fun aNameWithoutExtensionGetsOne() {
        assertEquals("app.apk", WebFiles.nameFor("app", apk))
        assertEquals("app.apk", WebFiles.nameFor("app.apk", apk))
        assertEquals("app.apk", WebFiles.nameFor("app.apk", "application/octet-stream"))
        assertEquals("doc.pdf", WebFiles.nameFor("doc", "application/pdf"))
    }
}
