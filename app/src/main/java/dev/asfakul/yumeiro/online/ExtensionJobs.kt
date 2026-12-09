/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * r44 (owner bug: "while updating any extension, it shows: rememberCoroutineScope left the composition").
 * Installs and updates were launched in the page's rememberCoroutineScope and wrapped in runCatching. Leaving the
 * page (or its Browse / Installed part) mid-update cancelled the install, runCatching caught the cancellation and
 * the error toast showed Compose's own text. Extension installs and updates now run here: one app-wide scope that
 * outlives pages, so an update started on a page finishes and reports once, wherever the person went.
 */
object ExtensionJobs {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Runs [block] outside any page; an uncaught failure is dropped (each caller shows its own message). */
    fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (t: Throwable) {
            android.util.Log.w("YuExtJobs", "extension job failed", t)
        }
    }

    /** A cancellation is never a failure to show to the person (it is not something they can fix). */
    fun isCancel(t: Throwable): Boolean = t is CancellationException
}
