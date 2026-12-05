/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.app.Notification
import android.app.NotificationManager
import android.content.Context

/**
 * r34 item 32: the notifications of one download (progress, and the "Saved" / "Failed" notice) go away when it is
 * paused or deleted. A stopped download is "closed": a progress tick that was already on its way when the work
 * stopped (a connection finishing its piece) is dropped instead of putting the notification back. A new run of the
 * download ([open]) shows progress again.
 */
object DownloadNotices {
    private val closed = HashSet<String>()

    /** The progress (and foreground) notification of download [id]; its end notice is this + [END_OFFSET]. */
    fun idFor(id: String): Int = 0x5000 + (id.hashCode() and 0xfff)
    const val END_OFFSET = 0x1000

    private fun nm(context: Context) = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** A run of download [id] starts: its notifications may show. */
    @Synchronized fun open(id: String) { closed.remove(id) }

    /** Posts [n] for download [id] unless the download was stopped or deleted since its run began. */
    @Synchronized fun post(context: Context, id: String, notifId: Int, n: Notification) {
        if (id in closed) return
        runCatching { nm(context).notify(notifId, n) }
    }

    /** Pause / delete: removes both notifications of [id] and keeps late progress ticks out. */
    @Synchronized fun close(context: Context, id: String) {
        closed.add(id)
        val n = idFor(id)
        runCatching { nm(context).cancel(n) }
        runCatching { nm(context).cancel(n + END_OFFSET) }
    }
}
