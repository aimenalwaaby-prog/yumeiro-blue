/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.reading

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Issue #79: once per app run, while online, manga and novels with saved chapters but no kept title page
 * (saved with an older version, or from another screen) get it, so they show their description and every chapter
 * offline. Runs in the background; never blocks a page.
 */
object ReadingBackfill {
    private const val TAG = "ReadingBackfill"
    private val ran = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Tests only: lets [runOnce] run again in the same process. */
    internal fun resetForTests() { ran.set(false) }

    fun runOnce(context: Context) {
        if (!dev.asfakul.yumeiro.network.Connectivity.isOnline(context) || !ran.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            runCatching { dev.asfakul.yumeiro.sources.manga.MangaOfflineBook.backfill(app) }.onFailure { Log.w(TAG, "manga", it) }
            runCatching {
                dev.asfakul.yumeiro.sources.novel.NovelSources.ensureLoaded(app)
                dev.asfakul.yumeiro.sources.novel.NovelOffline.backfill(app)
            }.onFailure { Log.w(TAG, "novels", it) }
        }
    }
}
