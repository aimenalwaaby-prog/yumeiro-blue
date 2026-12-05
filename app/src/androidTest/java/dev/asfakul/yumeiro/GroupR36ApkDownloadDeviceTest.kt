/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.web.WebDownloads
import dev.asfakul.yumeiro.online.web.WebFiles
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r36 B8 (issue #74, #62-8): an app downloaded in Yumeiro's browser could not be installed (it was saved as a
 * video). A local server hands over this app's own APK the way many hosts do (application/octet-stream, the
 * name only in Content-Disposition); the browser's download path must save it to Downloads as an installable
 * APK: installer MIME type, ".apk" name, a package Android can read, and an Install intent Android can open.
 * Log tag YuR36Apk (`R36_APK …`).
 */
@RunWith(AndroidJUnit4::class)
class GroupR36ApkDownloadDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private var id = -1L
    private fun log(s: String) = Log.i("YuR36Apk", s)

    @After fun tidy() {
        runCatching { if (id >= 0) ctx.getSystemService(DownloadManager::class.java).remove(id) }
        runCatching { server.close() }
    }

    @Test fun aBrowserApkSavesAsAnInstallableApp() {
        val apk = File(ctx.applicationInfo.sourceDir).readBytes()
        server.enqueue(MockResponse.Builder().code(200)
            .addHeader("Content-Type", "application/octet-stream")
            .addHeader("Content-Disposition", "attachment; filename=\"YuTest-app.apk\"")
            .body(Buffer().write(apk)).build())
        server.start()
        val url = server.url("/download?id=42").toString()
        // What the WebView DownloadListener gets from such a host.
        val req = WebDownloads.requestFor(url, "Mozilla/5.0", "attachment; filename=\"YuTest-app.apk\"", "application/octet-stream", "http://localhost/page", null)
        assertNotNull(req)
        log("R36_APK title=${req!!.title} handles=${WebFiles.handles(req, req.title)}")
        assertTrue("an APK is a file, not a video", WebFiles.handles(req, req.title))
        val name = "YuTest-${System.currentTimeMillis()}.apk"
        val err = InstrumentationRegistry.getInstrumentation().let { var e: String? = "not run"; it.runOnMainSync { e = WebFiles.save(ctx, req, name) }; e }
        assertEquals("save started", null, err)
        val dm = ctx.getSystemService(DownloadManager::class.java)
        var status = -1; var mime = ""; var local = ""
        val until = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < until) {
            dm.query(DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_SUCCESSFUL or DownloadManager.STATUS_FAILED))?.use { c ->
                while (c.moveToNext()) if (c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) == name) {
                    id = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                    status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    mime = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)).orEmpty()
                    local = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)).orEmpty()
                }
            }
            if (status >= 0) break
            Thread.sleep(500)
        }
        log("R36_APK status=$status mime=$mime local=$local bytes=${apk.size}")
        assertEquals("download finished", DownloadManager.STATUS_SUCCESSFUL, status)
        assertEquals(WebFiles.APK_MIME, mime)
        assertTrue("saved with its .apk name in Downloads: $local", local.endsWith(".apk") && "Download" in local)
        // The saved bytes are a package Android can read (this app itself).
        val copy = File(ctx.cacheDir, "r36_check.apk")
        dm.openDownloadedFile(id).use { fd -> android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { i -> copy.outputStream().use { i.copyTo(it) } } }
        val info = ctx.packageManager.getPackageArchiveInfo(copy.path, 0)
        log("R36_APK archive=${info?.packageName} size=${copy.length()}")
        assertEquals(ctx.packageName, info?.packageName)
        copy.delete()
        // Install opens Android's installer for it.
        val uri = dm.getUriForDownloadedFile(id)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, WebFiles.APK_MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val handlers = ctx.packageManager.queryIntentActivities(view, 0).map { it.activityInfo.packageName }
        log("R36_APK installers=$handlers")
        assertTrue("an installer opens it: $handlers", handlers.any { "packageinstaller" in it || "installer" in it })
    }
}
