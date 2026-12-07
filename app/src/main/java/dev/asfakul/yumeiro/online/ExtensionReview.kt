/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The "bridge" between download and install: the safety report ([ExtensionScanner]) is shown to the
 * user, who decides. The sheet is drawn by `ExtensionReviewHost` at the app root.
 */
object ExtensionReview {

    /** How much to ask before installing. */
    enum class Mode {
        /** Always show the report (single install / update the user tapped). */
        ALWAYS,
        /** Only ask when something was flagged (bulk installs). */
        IF_RISKY,
        /** Never ask (background auto-update): install unless it's flagged as dangerous. */
        AUTO,
    }

    data class Request(
        val name: String, val version: Int?, val source: String, val isUpdate: Boolean,
        val report: ExtensionScanner.Report, internal val answer: CompletableDeferred<Boolean>,
        /** r37 item 25: the extension's key; an update popup offers "Never show again" for it. */
        val key: String? = null,
    )

    private val _pending = MutableStateFlow<Request?>(null)
    val pending: StateFlow<Request?> = _pending.asStateFlow()
    private val queue = Mutex()

    /** Set by the UI host while it's on screen; without it, [Mode.AUTO] rules apply. */
    @Volatile var hostAttached = false

    /** Decision without asking: dangerous files are never installed silently. Pure → unit tested. */
    fun autoDecision(report: ExtensionScanner.Report) = report.readable && report.level != ExtensionScanner.Level.DANGER

    /**
     * R28 item 43: an automatic update may go ahead when it flags nothing dangerous that the version the user
     * already installed (and so already accepted) didn't flag too. Before, any extension whose installed build
     * already had a red finding (many CloudStream extensions load a helper library) was held back on every
     * update, so auto-update never updated it. A new dangerous finding still holds the update back. Pure → unit tested.
     */
    fun sameRisk(update: ExtensionScanner.Report, installed: ExtensionScanner.Report?): Boolean {
        if (installed == null || !update.readable || !installed.readable) return false
        fun danger(r: ExtensionScanner.Report) = r.findings.filter { it.level == ExtensionScanner.Level.DANGER }.map { it.title }.toSet()
        return installed.findings.isNotEmpty() && danger(installed).containsAll(danger(update))
    }

    fun needsAsking(mode: Mode, report: ExtensionScanner.Report): Boolean = when (mode) {
        Mode.ALWAYS -> true
        Mode.IF_RISKY -> report.level != ExtensionScanner.Level.SAFE || !report.readable
        Mode.AUTO -> false
    }

    // region r37 item 25: "Never show again" for one extension's update popup

    private const val MUTED_PREFS = "yu_ext_update_never"
    @Volatile private var prefs: android.content.SharedPreferences? = null
    private val muted: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /** Loads the extensions whose update popup the user silenced (called with the extension state). */
    fun attach(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(MUTED_PREFS, Context.MODE_PRIVATE)
        muted += p.getStringSet("keys", emptySet()).orEmpty()
        prefs = p
    }

    /** True when the user chose "Never show again" on this extension's update popup. */
    fun updateMuted(key: String?): Boolean = key != null && key in muted

    /** "Never show again": no more update popups or held-back notes for [key]; its own Update button still asks. */
    fun muteUpdates(key: String) {
        muted += key
        prefs?.edit()?.putStringSet("keys", synchronized(muted) { muted.toSet() })?.apply()
    }

    /** The popup's "Never show again": silences this extension and declines the update. */
    fun answerNever() {
        _pending.value?.key?.let { muteUpdates(it) }
        answer(false)
    }

    /**
     * Pure → unit tested. A silenced extension's update is never asked about again unless the user tapped that
     * extension's own Update ([Mode.ALWAYS]); background, bulk and repair updates skip it quietly.
     */
    fun silenced(mode: Mode, isUpdate: Boolean, key: String?): Boolean = isUpdate && mode != Mode.ALWAYS && updateMuted(key)

    internal fun resetMutedForTests() { muted.clear(); prefs = null }

    // endregion

    /** Returns true to go ahead with the install. */
    suspend fun decide(mode: Mode, name: String, version: Int?, source: String, isUpdate: Boolean, report: ExtensionScanner.Report, key: String? = null): Boolean {
        if (silenced(mode, isUpdate, key)) return false
        if (!needsAsking(mode, report) || !hostAttached) return autoDecision(report)
        return queue.withLock {
            val answer = CompletableDeferred<Boolean>()
            _pending.value = Request(name, version, source, isUpdate, report, answer, key)
            try { answer.await() } finally { if (_pending.value?.answer === answer) _pending.value = null }
        }
    }

    fun answer(install: Boolean) { _pending.value?.answer?.complete(install) }

    /** Thrown when the user chose not to install. The UI shows no error for it. */
    class Declined(name: String) : ExtensionManager.ExtensionException("$name wasn't installed")
}
