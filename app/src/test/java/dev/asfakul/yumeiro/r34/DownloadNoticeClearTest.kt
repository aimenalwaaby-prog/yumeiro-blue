/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.download.DownloadNotices
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Item
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Kind
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * r34 item 32: a download that was stopped or deleted kept its notification. Pause and Delete cancelled the work but
 * never the notifications: the progress one (re-posted by a progress tick that was already on its way when the
 * work stopped) and the "Saved" / "Failed" one of a download that is gone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadNoticeClearTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val nm get() = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun item(id: String, status: Status) = Item(
        id, "Frieren", "Hikari", "https://site.example/frieren", "Episode 1", null, emptyMap(), "https://cdn.example.org/$id.mp4", false,
        emptyMap(), "$id.mp4", status = status, kind = Kind.EPISODE, createdAt = 0,
    )

    private fun post(id: Int) {
        if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(android.app.NotificationChannel("downloads", "Downloads", NotificationManager.IMPORTANCE_LOW))
        nm.notify(id, NotificationCompat.Builder(ctx, "downloads").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Frieren").build())
    }

    private fun shown() = shadowOf(nm).allNotifications.size

    @org.junit.Before fun setUp() {
        // The app starts WorkManager itself (its manifest initializer is off); Delete and Pause cancel the work.
        runCatching { androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build()) }
    }

    @After fun tearDown() { nm.cancelAll(); OnlineDownloads.unloadForTests() }

    @Test fun deleteClearsTheProgressAndTheSavedNotice() {
        OnlineDownloads.setItemsForTest(ctx, listOf(item("a", Status.RUNNING)))
        val id = DownloadNotices.idFor("a")
        post(id); post(id + 0x1000)
        assertEquals(2, shown())
        OnlineDownloads.delete(ctx, "a")
        assertEquals("notifications left after delete", 0, shown())
    }

    @Test fun pauseClearsTheProgressNotice() {
        OnlineDownloads.setItemsForTest(ctx, listOf(item("b", Status.RUNNING)))
        post(DownloadNotices.idFor("b"))
        OnlineDownloads.pause(ctx, "b")
        assertEquals("progress notification left after pause", 0, shown())
    }

    @Test fun aLateProgressTickAfterTheStopIsDropped() {
        OnlineDownloads.setItemsForTest(ctx, listOf(item("c", Status.RUNNING)))
        OnlineDownloads.delete(ctx, "c")
        // A connection that was mid-read reports its piece after the delete.
        val n = NotificationCompat.Builder(ctx, "downloads").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Frieren").build()
        DownloadNotices.post(ctx, "c", DownloadNotices.idFor("c"), n)
        assertEquals("a stopped download posted its progress again", 0, shown())
        // A new run of the download (Retry / Resume) shows its progress again.
        DownloadNotices.open("c")
        DownloadNotices.post(ctx, "c", DownloadNotices.idFor("c"), n)
        assertTrue(shown() == 1)
    }
}
