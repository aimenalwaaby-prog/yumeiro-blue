/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.security.TrustedSources
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_UPDATEMANAGER_HOT_1 = Regex("[^A-Za-z0-9._-]")

/**
 * Process-wide coordinator for checking, downloading and installing updates from GitHub Releases.
 *
 * Downloads run in the system [DownloadManager], so they continue when the dialog is dismissed
 * ("Download in background"), survive process death, and show native progress in the shade.
 */
class UpdateManager private constructor(context: Context) {

    private val app = context.applicationContext
    private val prefs = UpdatePreferences(app)
    // Round 12: the phone app running on a TV fetches Yumeiro TV (same package: it installs over).
    private val client = GitHubReleaseClient(wantTv = { wantsTvEdition() })

    /** The TV app, or the phone app on a device that is a TV. */
    internal fun wantsTvEdition(): Boolean =
        dev.asfakul.yumeiro.Edition.isTv || runCatching { dev.asfakul.yumeiro.ui.tv.TvMode.detect(app) }.getOrDefault(false)
    private val downloadManager = app.getSystemService(DownloadManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Whether the update popup is currently shown (independent from the download state). */
    private val _dialogVisible = MutableStateFlow(false)
    val dialogVisible: StateFlow<Boolean> = _dialogVisible.asStateFlow()

    private val _autoCheck = MutableStateFlow(prefs.autoCheckEnabled)
    val autoCheckEnabled: StateFlow<Boolean> = _autoCheck.asStateFlow()

    private val _lastChecked = MutableStateFlow(prefs.lastCheckedAt)
    val lastCheckedAt: StateFlow<Long> = _lastChecked.asStateFlow()

    // R28 item 36: loaded before any check, so the very first check already uses the right channel.
    private val _betaUpdates = MutableStateFlow(prefs.betaUpdates.also { UpdateConfig.betaUpdates = it })
    val betaUpdates: StateFlow<Boolean> = _betaUpdates.asStateFlow()

    /** R28 item 36: set by [returnToStable] when the newest Stable is older than this Beta (Android blocks that). */
    private val _rollback = MutableStateFlow<RollbackState?>(null)
    val rollback: StateFlow<RollbackState?> = _rollback.asStateFlow()

    val isBetaBuild: Boolean get() = UpdateConfig.isBetaBuild

    val usesAuthenticatedChannel: Boolean get() = UpdateConfig.hasToken
    val currentVersionName: String get() = UpdateConfig.currentVersionName
    val releasesPageUrl: String get() = UpdateConfig.releasesPage

    private val _seamless = MutableStateFlow(prefs.seamlessUpdates)
    val seamlessUpdates: StateFlow<Boolean> = _seamless.asStateFlow()

    /** True while the current download/install was started silently (no popup, no prompts). */
    private var silentFlow = false
    private var idleInstallJob: Job? = null

    private var checkJob: Job? = null
    private var pollJob: Job? = null
    private var startupDone = false

    // ------------------------------------------------------------------------------- lifecycle

    /** Called once per process from MainActivity: restores downloads and runs the auto-check. */
    fun onAppStart(autoCheckAllowedForBuild: Boolean) {
        if (startupDone) return
        startupDone = true
        cleanupStaleApks()
        // N3-1: restoring asks the system DownloadManager (a provider call) — never on the main thread.
        scope.launch {
            // R28 item 36: the old separate Beta app is still here: say once that its data can come over.
            withContext(Dispatchers.IO) { runCatching { LegacyBetaMigration.postInboxOnce(app) } }
            if (restoreDownload()) return@launch
            if (autoCheckAllowedForBuild && prefs.autoCheckEnabled) checkForUpdates(userInitiated = false)
        }
    }

    fun setSeamlessUpdates(enabled: Boolean) {
        prefs.seamlessUpdates = enabled
        _seamless.value = enabled
    }

    /** Seamless mode is possible only when "Install unknown apps" is already allowed. */
    private fun canGoSilent(): Boolean = false // the user always confirms updates

    /**
     * Called by [AppVisibility] whenever the app moves to the background. A silently downloaded
     * update is installed only then (and only when nothing is playing), so the user is never
     * kicked out of the app — the next launch simply opens the new version.
     */
    internal fun onAppBackgrounded() {
        val s = _state.value as? UpdateState.ReadyToInstall ?: return
        if (!silentFlow) return
        idleInstallJob?.cancel()
        idleInstallJob = scope.launch {
            // Short grace period (rotation, share sheets, quick app switches), then wait for silence.
            delay(IDLE_GRACE_MS)
            while (isActive && (AppVisibility.isForeground || isMediaPlaying())) delay(IDLE_RECHECK_MS)
            if (!isActive || _state.value != s) return@launch
            prefs.pendingUpdatedVersion = s.release.versionName
            install()
        }
    }

    internal fun onAppForegrounded() { idleInstallJob?.cancel() }

    private fun isMediaPlaying(): Boolean = runCatching {
        app.getSystemService(android.media.AudioManager::class.java)?.isMusicActive == true
    }.getOrDefault(false)

    internal val isSilentFlow: Boolean get() = silentFlow

    /**
     * R28 item 36: the "Beta updates" switch. Changing it forgets what the other channel found (a Beta waiting or
     * downloading is dropped when Betas are turned off) and checks again; nothing is uninstalled, no data is touched.
     */
    fun setBetaUpdates(enabled: Boolean, check: Boolean = true) {
        prefs.betaUpdates = enabled
        UpdateConfig.betaUpdates = enabled
        _betaUpdates.value = enabled
        _rollback.value = null
        checkJob?.cancel()
        val pending = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Downloading -> s.release
            is UpdateState.ReadyToInstall -> s.release
            is UpdateState.Failed -> s.release
            else -> null
        }
        if (!enabled && pending != null && pending.tagName.startsWith(UpdateConfig.BETA_TAG_PREFIX)) {
            pollJob?.cancel()
            val id = prefs.downloadId
            if (id >= 0) runCatching { downloadManager.remove(id) }
            prefs.clearDownload()
            UpdateNotifier.cancel(app)
        }
        if (_state.value !is UpdateState.Installing) _state.value = UpdateState.Idle
        prefs.clearSnooze()
        if (check) checkForUpdates(userInitiated = true)
    }

    /**
     * R28 item 36, rollback: turns Beta updates off and looks for the newest Stable. If it is newer than this Beta it is
     * offered as a normal update. If not, Android refuses to install an older versionCode over a newer one, so
     * [rollback] tells the UI to guide the user: save a backup, remove this Beta, install the Stable, restore.
     */
    fun returnToStable() {
        setBetaUpdates(false, check = false)
        if (checkJob?.isActive == true) return
        checkJob = scope.launch {
            _state.value = UpdateState.Checking
            try {
                val release = client.fetchLatestRelease()
                markChecked()
                if (isNewer(release)) {
                    _state.value = UpdateState.Available(release)
                    _dialogVisible.value = true
                } else {
                    _state.value = UpdateState.UpToDate(System.currentTimeMillis())
                    if (UpdateConfig.isBetaBuild) _rollback.value = RollbackState(release)
                }
            } catch (t: Throwable) {
                _state.value = UpdateState.Failed(dev.asfakul.yumeiro.online.OnlineErrors.friendly(t, tr(R.string.update_check_failed, "Update check failed.")))
            }
        }
    }

    fun dismissRollback() { _rollback.value = null }

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.autoCheckEnabled = enabled
        _autoCheck.value = enabled
    }

    // ---------------------------------------------------------------------------------- check

    fun checkForUpdates(userInitiated: Boolean) {
        val current = _state.value
        if (current is UpdateState.Downloading || current is UpdateState.Installing) {
            if (userInitiated) _dialogVisible.value = true
            return
        }
        if (current is UpdateState.ReadyToInstall && userInitiated) {
            _dialogVisible.value = true
            return
        }
        if (checkJob?.isActive == true) return
        checkJob = scope.launch {
            _state.value = UpdateState.Checking
            try {
                val release = client.fetchLatestRelease()
                markChecked()
                if (isNewer(release)) {
                    _state.value = UpdateState.Available(release)
                    runCatching {
                        dev.asfakul.yumeiro.notify.Inbox.add(app, dev.asfakul.yumeiro.notify.Inbox.Item(
                            id = "update-${release.versionName}", kind = dev.asfakul.yumeiro.notify.Inbox.Kind.UPDATE,
                            title = if (GitHubReleaseClient.isTvAsset(release.asset.name) && !dev.asfakul.yumeiro.Edition.isTv) tr(R.string.yumeiro_tv_is_ready_for_this, "Yumeiro TV is ready for this TV") else "Yumeiro v${release.versionName} is available",
                            body = tr(R.string.tap_to_see_whats_new_and, "Tap to see what's new and update. Nothing installs without your OK."),
                            at = System.currentTimeMillis(), link = "update",
                        ))
                    }
                    if (userInitiated) prefs.clearSnooze()
                    if (userInitiated || !prefs.isSnoozed(release.versionName)) _dialogVisible.value = true
                } else {
                    _state.value = UpdateState.UpToDate(System.currentTimeMillis())
                }
            } catch (t: Throwable) {
                // Silent on automatic checks: never bother the user with a popup for a failed check.
                _state.value = if (userInitiated) {
                    UpdateState.Failed(dev.asfakul.yumeiro.online.OnlineErrors.friendly(t, tr(R.string.update_check_failed, "Update check failed.")))
                } else UpdateState.Idle
            }
        }
    }

    private fun isNewer(release: ReleaseInfo): Boolean {
        // A different app for this device (phone build on a TV): offer it even at the same version.
        if (GitHubReleaseClient.isTvAsset(release.asset.name) != dev.asfakul.yumeiro.Edition.isTv) return true
        val code = release.versionCode
        if (code != null && code > 0) return code > UpdateConfig.currentVersionCode
        return SemVer.isNewer(release.versionName, UpdateConfig.currentVersionName)
    }

    private fun markChecked() {
        val now = System.currentTimeMillis()
        prefs.lastCheckedAt = now
        _lastChecked.value = now
    }

    // ------------------------------------------------------------------------------- dialog

    fun showDialog() { _dialogVisible.value = true }

    /** "Remind me later": hide the popup and snooze this version for 24 hours. */
    fun remindLater() {
        (_state.value as? UpdateState.Available)?.let {
            prefs.snooze(it.release.versionName, System.currentTimeMillis() + SNOOZE_MS)
        }
        _dialogVisible.value = false
    }

    /** Hide the popup while the download keeps running in the system DownloadManager. */
    fun continueInBackground() { _dialogVisible.value = false }

    fun dismissDialog() {
        _dialogVisible.value = false
        val s = _state.value
        if (s is UpdateState.Failed || s is UpdateState.UpToDate) _state.value = UpdateState.Idle
    }

    // ----------------------------------------------------------------------------- download

    fun startDownload() = startDownload(silent = false)

    private fun startDownload(silent: Boolean) {
        silentFlow = silent
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release ?: return
            else -> return
        }
        scope.launch {
            _state.value = UpdateState.Downloading(release, 0, release.asset.sizeBytes, 0, queued = true, stage = DownloadStage.PREPARING)
            try {
                // N3-1: folder listing/deleting and the DownloadManager calls are disk/IPC work: IO thread.
                val dir = withContext(Dispatchers.IO) { updatesDir()?.also { d -> d.listFiles()?.forEach { it.delete() } } }
                    ?: throw IllegalStateException("Storage is not available.")
                val target = File(dir, safeFileName(release))
                val resolved = client.resolveDownload(release)
                if (!TrustedSources.isGitHubDownloadHost(resolved.url)) {
                    throw IllegalStateException("Update stopped: the download link isn't from the official Yumeiro release.")
                }
                val request = DownloadManager.Request(Uri.parse(resolved.url))
                    .setTitle("Yumeiro ${release.tagName}")
                    .setDescription(tr(R.string.downloading_update, "Downloading update…"))
                    .setMimeType(APK_MIME)
                    // Always visible: an update download is never hidden from the user. Item 50: Yumeiro shows the
                    // progress itself (a tap opens the update window; the system's own notification can't open the
                    // app). Without notification permission the system's notification stays, as before.
                    .setNotificationVisibility(if (UpdateNotifier.canNotify(app)) DownloadManager.Request.VISIBILITY_HIDDEN else DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(true)
                    .setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, "updates/${target.name}")
                if (resolved.needsAuthHeader) {
                    request.addRequestHeader("Authorization", "Bearer ${UpdateConfig.token}")
                    request.addRequestHeader("Accept", "application/octet-stream")
                }
                val id = withContext(Dispatchers.IO) { downloadManager.enqueue(request) }
                prefs.downloadId = id
                prefs.downloadRelease = ReleaseCodec.encode(release)
                prefs.downloadSilent = silent
                UpdateNotifier.cancel(app)
                pollDownload(id, release)
            } catch (t: Throwable) {
                prefs.clearDownload()
                _state.value = UpdateState.Failed(dev.asfakul.yumeiro.online.OnlineErrors.friendly(t, tr(R.string.couldnt_start_the_download, "Couldn't start the download.")), release)
            }
        }
    }

    fun cancelDownload() {
        pollJob?.cancel()
        val id = prefs.downloadId
        if (id >= 0) runCatching { downloadManager.remove(id) }
        UpdateNotifier.cancel(app)
        val release = (state.value as? UpdateState.Downloading)?.release
        prefs.clearDownload()
        _state.value = release?.let { UpdateState.Available(it) } ?: UpdateState.Idle
    }

    private fun pollDownload(id: Long, release: ReleaseInfo) {
        pollJob?.cancel()
        pollJob = scope.launch {
            var lastBytes = 0L
            var lastTime = System.currentTimeMillis()
            var speed = 0L
            var lastPct = -2
            var lastQueued = false
            while (isActive) {
                val snap = withContext(Dispatchers.IO) { query(id) }
                if (snap == null) {
                    // Removed externally (e.g. user cancelled from the notification shade).
                    UpdateNotifier.cancel(app)
                    prefs.clearDownload()
                    _state.value = UpdateState.Available(release)
                    return@launch
                }
                when (snap.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> { onDownloadFinished(release, snap); return@launch }
                    DownloadManager.STATUS_FAILED -> {
                        UpdateNotifier.cancel(app)
                        prefs.clearDownload()
                        val msg = UpdateStatusText.downloadFailed(snap.reason)
                        if (silentFlow) {
                            // Silent attempt failed: stay quiet, the next check retries.
                            _state.value = UpdateState.Available(release)
                        } else {
                            _state.value = UpdateState.Failed(msg, release)
                            if (!_dialogVisible.value) UpdateNotifier.notifyFailed(app, msg)
                        }
                        return@launch
                    }
                    else -> {
                        val now = System.currentTimeMillis()
                        val dt = now - lastTime
                        if (dt >= 1000) {
                            speed = ((snap.downloaded - lastBytes) * 1000 / dt).coerceAtLeast(0)
                            lastBytes = snap.downloaded
                            lastTime = now
                        }
                        val total = if (snap.total > 0) snap.total else release.asset.sizeBytes
                        val queued = snap.status == DownloadManager.STATUS_PENDING || snap.status == DownloadManager.STATUS_PAUSED
                        _state.value = UpdateState.Downloading(
                            release, snap.downloaded, total, speed,
                            queued = queued,
                            stage = UpdateStatusText.stageOf(snap.status, snap.reason, snap.downloaded),
                        )
                        val pct = if (total > 0) (snap.downloaded * 100 / total).toInt() else -1
                        if (pct != lastPct || queued != lastQueued) { lastPct = pct; lastQueued = queued; UpdateNotifier.notifyProgress(app, release.tagName, snap.downloaded, total, queued) }
                    }
                }
                delay(POLL_MS)
            }
        }
    }

    private suspend fun onDownloadFinished(release: ReleaseInfo, snap: Snapshot) {
        UpdateNotifier.cancel(app) // the progress; "ready" / "failed" replace it when they're due
        val file = snap.localUri?.let { Uri.parse(it).path }?.let(::File)
            ?: withContext(Dispatchers.IO) { File(updatesDir(), safeFileName(release)) }
        try {
            val total = if (snap.total > 0) snap.total else release.asset.sizeBytes
            _state.value = UpdateState.Downloading(release, total, total, 0, stage = DownloadStage.VERIFYING)
            withContext(Dispatchers.IO) { ApkInstaller.verify(app, file, release.asset.sha256) }
            _state.value = UpdateState.ReadyToInstall(release, file.absolutePath)
            if (silentFlow && ApkInstaller.canInstallPackages(app)) {
                // No popup and no notification: install as soon as the app is idle.
                if (!AppVisibility.isForeground) onAppBackgrounded()
            } else if (canGoSilent()) {
                // The user already said "Update": no second "Install now" step, go straight on.
                install()
            } else if (!_dialogVisible.value) {
                UpdateNotifier.notifyReady(app, release.versionName)
            }
        } catch (t: Throwable) {
            withContext(Dispatchers.IO) { file.delete() }
            prefs.clearDownload()
            val msg = t.message ?: tr(R.string.the_downloaded_update_could_not_be, "The downloaded update could not be verified.")
            if (silentFlow) {
                _state.value = UpdateState.Idle
            } else {
                _state.value = UpdateState.Failed(msg, release)
                if (!_dialogVisible.value) UpdateNotifier.notifyFailed(app, msg)
            }
        }
    }

    /** Entry point from [DownloadCompleteReceiver] (may run in a fresh process). */
    internal fun onSystemDownloadComplete(id: Long, done: () -> Unit) {
        if (id != prefs.downloadId) { done(); return }
        val release = ReleaseCodec.decode(prefs.downloadRelease)
        if (release == null) { done(); return }
        scope.launch {
            try {
                if (pollJob?.isActive == true) return@launch // in-process poller will handle it
                val snap = withContext(Dispatchers.IO) { query(id) } ?: return@launch
                if (snap.status == DownloadManager.STATUS_SUCCESSFUL) onDownloadFinished(release, snap)
            } finally {
                done()
            }
        }
    }

    // ------------------------------------------------------------------------------ install

    /** Returns false when the user must first allow "Install unknown apps" for Yumeiro. */
    fun needsInstallPermission(): Boolean = !ApkInstaller.canInstallPackages(app)

    fun installPermissionIntent() = ApkInstaller.unknownSourcesSettingsIntent(app)

    fun install() {
        val s = _state.value as? UpdateState.ReadyToInstall ?: return
        scope.launch {
            _state.value = UpdateState.Installing(s.release)
            // UPD-MSG-1: remember the version for every install (not only silent ones), so the new version can say
            // "Update completed" once Android has replaced the app.
            prefs.pendingUpdatedVersion = s.release.versionName
            try {
                val file = File(s.apkPath)
                ApkInstaller.verify(app, file, s.release.asset.sha256)
                ApkInstaller.install(app, file)
                UpdateNotifier.cancel(app)
            } catch (t: Throwable) {
                prefs.pendingUpdatedVersion = null
                _state.value = UpdateState.Failed(dev.asfakul.yumeiro.online.OnlineErrors.friendly(t, tr(R.string.the_update_couldnt_be_installed, "The update couldn't be installed.")), s.release)
            }
        }
    }

    /**
     * The system still wants a confirmation (Android 9–11, or a device that ignores
     * USER_ACTION_NOT_REQUIRED). In the foreground we show it right away; in the background we
     * post a quiet notification instead of throwing a dialog over whatever the user is doing.
     */
    internal fun onUserActionRequired(confirm: Intent) {
        if (AppVisibility.isForeground || !silentFlow) {
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { app.startActivity(confirm); return } catch (_: Exception) { }
        }
        val s = _state.value
        if (s is UpdateState.Installing) scope.launch { restoreDownload() }
        prefs.pendingUpdatedVersion = null
        (s as? UpdateState.Installing)?.release?.let { UpdateNotifier.notifyReady(app, it.versionName) }
    }

    internal fun onInstallSucceeded() {
        prefs.clearDownload()
        _dialogVisible.value = false
    }

    internal fun onInstallCancelled() {
        prefs.pendingUpdatedVersion = null
        val s = _state.value
        if (s is UpdateState.Installing) scope.launch { restoreDownload() }
    }

    internal fun onInstallFailed(message: String) {
        prefs.pendingUpdatedVersion = null
        val release = (state.value as? UpdateState.Installing)?.release
        if (silentFlow && !AppVisibility.isForeground) {
            // Background attempt: don't pop a dialog; fall back to the normal flow next launch.
            silentFlow = false
            prefs.clearDownload()
            _state.value = release?.let { UpdateState.Available(it) } ?: UpdateState.Idle
            return
        }
        _state.value = UpdateState.Failed(message, release)
        _dialogVisible.value = true
    }

    // ------------------------------------------------------------------------------ helpers

    /** Restores an in-flight or finished download after process restart. Returns true if found. */
    private suspend fun restoreDownload(): Boolean {
        val id = prefs.downloadId
        val release = ReleaseCodec.decode(prefs.downloadRelease)
        if (id < 0 || release == null) return false
        silentFlow = false // silent installs removed; a restored download always asks the user
        if (!isNewer(release)) { prefs.clearDownload(); return false }
        val snap = withContext(Dispatchers.IO) { query(id) } ?: run { prefs.clearDownload(); return false }
        return when (snap.status) {
            DownloadManager.STATUS_SUCCESSFUL -> {
                scope.launch { onDownloadFinished(release, snap) }
                true
            }
            DownloadManager.STATUS_FAILED -> { prefs.clearDownload(); false }
            else -> {
                _state.value = UpdateState.Downloading(release, snap.downloaded, snap.total, 0, queued = true)
                pollDownload(id, release)
                true
            }
        }
    }

    private fun cleanupStaleApks() {
        if (prefs.downloadId >= 0) return
        // R15: listing and deleting files is disk I/O; StrictMode flagged it on the main thread at startup.
        scope.launch(Dispatchers.IO) { updatesDir()?.listFiles()?.forEach { it.delete() } }
    }

    private fun updatesDir(): File? =
        app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, "updates") }?.apply { mkdirs() }

    private fun safeFileName(release: ReleaseInfo): String =
        release.asset.name.replace(RX_UPDATEMANAGER_HOT_1, "_").ifBlank { "update.apk" }

    private data class Snapshot(
        val status: Int, val reason: Int, val downloaded: Long, val total: Long, val localUri: String?,
    )

    private fun query(id: Long): Snapshot? {
        val cursor: Cursor = runCatching { downloadManager.query(DownloadManager.Query().setFilterById(id)) }
            .getOrNull() ?: return null
        return runCatching { cursor.use { c -> readSnapshot(c) } }.getOrNull()
    }

    private fun readSnapshot(cursor: Cursor): Snapshot? {
        cursor.let { c ->
            if (!c.moveToFirst()) return null
            fun col(name: String) = c.getColumnIndexOrThrow(name)
            return Snapshot(
                status = c.getInt(col(DownloadManager.COLUMN_STATUS)),
                reason = c.getInt(col(DownloadManager.COLUMN_REASON)),
                downloaded = c.getLong(col(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = c.getLong(col(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                localUri = c.getString(col(DownloadManager.COLUMN_LOCAL_URI)),
            )
        }
    }


    companion object {
        private const val APK_MIME = "application/vnd.android.package-archive"
        private const val POLL_MS = 400L
        private const val SNOOZE_MS = 24L * 60 * 60 * 1000
        private const val IDLE_GRACE_MS = 15_000L
        private const val IDLE_RECHECK_MS = 60_000L

        @Volatile private var instance: UpdateManager? = null

        fun get(context: Context): UpdateManager =
            instance ?: synchronized(this) {
                instance ?: UpdateManager(context).also { instance = it }
            }
    }
}
