/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import dev.asfakul.yumeiro.backup.Backup
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException
import kotlin.concurrent.thread

/**
 * R28 item 36. Only switched on in the last update of the old separate "Yumeiro Beta" app (Gradle property
 * `yumeiro.legacyBetaBridge`). The one Yumeiro app reads `content://<old beta package>.migrate/backup` once to take
 * over profiles, history, library, settings and sources ([LegacyBetaMigration]). It is a normal Yumeiro backup
 * without keys and sign-ins ([Backup.Section.SECRETS] never leaves unencrypted).
 *
 * Every call checks [callerAllowed]: the caller must be a Yumeiro package signed with the same key as this app.
 */
class MigrationExportProvider : ContentProvider() {
    override fun onCreate() = true

    internal fun callerAllowed(): Boolean {
        val ctx = context ?: return false
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        val pm = ctx.packageManager
        val names = pm.getPackagesForUid(uid).orEmpty()
        if (names.none { it == UNIFIED_PREFIX || it.startsWith("$UNIFIED_PREFIX.") }) return false
        return pm.checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!callerAllowed()) throw SecurityException("Not a Yumeiro app signed with the same key")
        if (mode != "r" || uri.lastPathSegment != PATH) throw FileNotFoundException(uri.toString())
        val ctx = context!!.applicationContext
        val (read, write) = ParcelFileDescriptor.createReliablePipe()
        thread(name = "yu-migrate-export", isDaemon = true) {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                runCatching { runBlocking { Backup.export(ctx, out, Backup.Section.entries.toSet() - Backup.Section.SECRETS, kind = "migrate") } }
                    .onFailure { Log.w(TAG, "export failed", it); runCatching { write.closeWithError(it.message ?: "export failed") } }
            }
        }
        return read
    }

    override fun getType(uri: Uri) = "application/zip"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        const val PATH = "backup"
        private const val UNIFIED_PREFIX = "dev.asfakul.yumeiro"
        private const val TAG = "YuMigrate"
    }
}
