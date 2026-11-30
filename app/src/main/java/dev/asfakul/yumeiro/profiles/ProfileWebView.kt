/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import java.io.File

/**
 * R28-33: every profile has its own web sign-ins (Google / YouTube, websites, Telegram). The WebView keeps
 * cookies, storage and caches in one folder per process; profiles other than the default one get their own
 * folder (`app_webview_p<id>`) with [WebView.setDataDirectorySuffix], set once at process start before any
 * WebView exists. Switching profile restarts the app, so a process only ever sees one profile's web data.
 * The default profile keeps the folder from before profiles, so nothing moves on update.
 *
 * Android 7–8 (the TV build) has no data-directory suffix: there the shared cookie store is emptied whenever
 * a different profile opens than the one that used it last, so one profile never inherits another's sign-ins.
 */
object ProfileWebView {
    private const val TAG = "ProfileWebView"
    /** "_" files are never backed up ([dev.asfakul.yumeiro.backup.Backup.prefIncluded]). */
    private const val PREFS = "_profile_webview"

    /** The data-directory suffix of [profileId]'s WebView, or null for the default profile. Pure. */
    fun suffix(profileId: String): String? = if (profileId == Profiles.DEFAULT) null else "p$profileId"

    /** Call first thing in Application.onCreate, before anything creates a WebView. */
    fun apply(context: Context) {
        val id = runCatching { Profiles.currentId(context) }.getOrDefault(Profiles.DEFAULT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val s = suffix(id) ?: return
            runCatching { WebView.setDataDirectorySuffix(s) }.onFailure { Log.w(TAG, "suffix", it) }
            return
        }
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = p.getString("owner", Profiles.DEFAULT)
        if (last == id) return
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }.onFailure { Log.w(TAG, "clear", it) }
        p.edit().putString("owner", id).commit()
    }

    /** The removed profile [profileId]'s own WebView folders. */
    fun forget(context: Context, profileId: String) {
        val s = suffix(profileId) ?: return
        val app = context.applicationContext
        listOf(File(app.dataDir, "app_webview_$s"), File(app.cacheDir, "WebView_$s"), File(app.dataDir, "app_hws_webview_$s"))
            .forEach { runCatching { it.deleteRecursively() } }
    }
}
