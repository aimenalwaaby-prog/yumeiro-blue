/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.backup.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * R28 item 36: moving from the old separate "Yumeiro Beta" app (`dev.asfakul.yumeiro.beta`) into the one Yumeiro app.
 *
 * Android never lets one package update another, so the move is: the old Beta gets one last update (the bridge
 * build, `yumeiro.legacyBetaBridge`) that can hand over its data ([MigrationExportProvider], same signing key only);
 * the user installs the one app; this class copies the data across once, turns Beta updates on (they had chosen
 * Beta), restarts, and then offers to remove the old app. Nothing is removed without the user's OK.
 */
object LegacyBetaMigration {
    const val DONE = "done"
    const val DECLINED = "declined"

    val legacyPackage: String get() = BuildConfig.LEGACY_BETA_PACKAGE
    private val authority: String get() = "$legacyPackage.migrate"
    val exportUri: Uri get() = Uri.parse("content://$authority/${MigrationExportProvider.PATH}")

    enum class Stage { NONE, NEEDS_BRIDGE, READY, DONE_REMOVE_OLD }

    fun isLegacyInstalled(context: Context): Boolean = !BuildConfig.LEGACY_BETA_BRIDGE && runCatching {
        context.packageManager.getPackageInfo(legacyPackage, 0); true
    }.getOrDefault(false)

    /** The installed old Beta is the bridge build (it can hand over its data) and is signed with our key. */
    fun canExport(context: Context): Boolean {
        val pm = context.packageManager
        if (pm.resolveContentProvider(authority, 0) == null) return false
        return runCatching { pm.checkSignatures(context.packageName, legacyPackage) == PackageManager.SIGNATURE_MATCH }.getOrDefault(false)
    }

    fun stage(context: Context): Stage {
        if (!isLegacyInstalled(context)) return Stage.NONE
        return when (UpdatePreferences(context).legacyMigration) {
            DONE -> Stage.DONE_REMOVE_OLD
            DECLINED -> Stage.NONE
            else -> if (canExport(context)) Stage.READY else Stage.NEEDS_BRIDGE
        }
    }

    /**
     * Copies the old Beta's backup into a private file once (the provider builds it on the fly), then stages it like
     * a normal restore ([Backup.stage]); the app must restart afterwards ([Backup.restartApp]). Returns the number of
     * entries taken over. Keys and sign-ins never travel (they would need a password-locked backup).
     */
    suspend fun migrate(context: Context): Int = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val tmp = File(app.cacheDir, "legacy-beta-migration.zip")
        try {
            (app.contentResolver.openInputStream(exportUri) ?: error("The old Yumeiro Beta app didn't answer")).use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            val n = Backup.stage(app, { tmp.inputStream() }, Backup.Section.entries.toSet() - Backup.Section.SECRETS)
            // Applied with the restore after the restart; mt_updater is never part of a backup, so set it here.
            UpdatePreferences(app).apply { betaUpdates = true; legacyMigration = DONE }
            UpdateConfig.betaUpdates = true
            n
        } finally { tmp.delete() }
    }

    fun decline(context: Context) { UpdatePreferences(context).legacyMigration = DECLINED }

    /** System "Uninstall Yumeiro Beta?" prompt; the user decides. */
    fun uninstallIntent(): Intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$legacyPackage")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** One inbox note when the old Beta app is still on the device and its data hasn't been moved yet. */
    fun postInboxOnce(context: Context) {
        if (stage(context) !in setOf(Stage.READY, Stage.NEEDS_BRIDGE)) return
        runCatching {
            dev.asfakul.yumeiro.notify.Inbox.add(context, dev.asfakul.yumeiro.notify.Inbox.Item(
                id = "legacy-beta-migration", kind = dev.asfakul.yumeiro.notify.Inbox.Kind.UPDATE,
                title = dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.yumeiro_beta_is_now_part_of, "Yumeiro Beta is now part of Yumeiro"),
                body = dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.bring_your_profiles_history_and_settings, "Bring your profiles, history and settings over from the old Beta app in Settings → App updates."),
                at = System.currentTimeMillis(), link = "settings",
            ))
        }
    }
}
