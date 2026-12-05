/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.AppMessages

/**
 * r36 B8 (issue #74, #62-8): a file from a web page that is not a video or audio (an app, a pack, a document)
 * is saved the way a browser saves it, not by the video downloader. Before, an APK became "….mp4" in the
 * Movies folder and could not be installed. Now Android's own download manager saves it to Downloads with its
 * real name and type (an APK as application/vnd.android.package-archive), shows its progress notification, and
 * a finished APK offers Install (Android asks to allow installs from Yumeiro the first time).
 */
object WebFiles {
    const val APK_MIME = "application/vnd.android.package-archive"
    private const val PREFS = "web_files"
    private const val KEY = "pending"

    /** Extension → type for the files people download from pages. */
    private val TYPES = mapOf(
        "apk" to APK_MIME, "xapk" to "application/octet-stream", "apks" to "application/octet-stream", "apkm" to "application/octet-stream",
        "zip" to "application/zip", "rar" to "application/vnd.rar", "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar", "gz" to "application/gzip", "exe" to "application/vnd.microsoft.portable-executable",
        "msi" to "application/x-msi", "dmg" to "application/x-apple-diskimage", "iso" to "application/x-iso9660-image",
        "pdf" to "application/pdf", "epub" to "application/epub+zip", "cbz" to "application/vnd.comicbook+zip",
        "cbr" to "application/vnd.comicbook-rar", "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel", "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint", "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "txt" to "text/plain", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif",
        "webp" to "image/webp", "srt" to "application/x-subrip", "ass" to "text/x-ssa", "vtt" to "text/vtt", "json" to "application/json",
    )
    private val GENERIC = setOf("", "application/octet-stream", "binary/octet-stream", "application/force-download", "application/download", "application/x-download")

    private fun ext(name: String) = name.trim().substringAfterLast('.', "").lowercase()
    private fun cleanMime(m: String?) = m?.substringBefore(';')?.trim()?.lowercase().orEmpty()

    /** A plain file (not media, not a playlist): by its type, or by its name when the type is generic. Pure. */
    fun isFile(mimeType: String?, fileName: String, url: String): Boolean {
        val mime = cleanMime(mimeType)
        if (WebDownloads.isPlayable(mimeType, fileName, url)) return false
        val e = ext(fileName).ifEmpty { ext(url.substringBefore('#').substringBefore('?').substringAfterLast('/')) }
        if (e in TYPES) return true
        return mime !in GENERIC && !mime.startsWith("video/") && !mime.startsWith("audio/")
    }

    /** The type to save [fileName] as: an APK is always the installer type, whatever the server says. Pure. */
    fun mimeFor(mimeType: String?, fileName: String): String {
        val mime = cleanMime(mimeType)
        TYPES[ext(fileName)]?.let { t -> return if (t == "application/octet-stream" && mime !in GENERIC) mime else t }
        return mime.ifEmpty { "application/octet-stream" }
    }

    /** [fileName] with the extension its type calls for when it has none (\"app\" + APK → \"app.apk\"). Pure. */
    fun nameFor(fileName: String, mimeType: String?): String {
        if (ext(fileName) in TYPES) return fileName
        val mime = cleanMime(mimeType)
        val e = TYPES.entries.firstOrNull { it.value == mime && it.value != "application/octet-stream" }?.key ?: return fileName
        return "$fileName.$e"
    }

    /** True when [req] goes to [save] instead of the video downloader. */
    fun handles(req: StreamRequest, title: String): Boolean {
        val scheme = req.url.substringBefore(':').lowercase()
        if (scheme != "http" && scheme != "https") return false
        if (req.resolvedFormat() == StreamFormat.HLS || req.resolvedFormat() == StreamFormat.DASH) return false
        return isFile(null, title, req.url)
    }

    /** Saves [req] to Downloads with the system download manager. Returns an error text, or null when started. */
    fun save(context: Context, req: StreamRequest, fileName: String): String? = runCatching {
        val name = fileName.map { c -> if (c == '/' || c == '\\' || c.code < 0x20) '_' else c }.joinToString("").trim().ifBlank { "download" }.take(120)
        val mime = mimeFor(null, name)
        val r = DownloadManager.Request(Uri.parse(req.url))
            .setTitle(name)
            .setMimeType(mime)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        req.requestHeaders().forEach { (k, v) -> r.addRequestHeader(k, v) }
        req.userAgent?.takeIf { it.isNotBlank() }?.let { r.addRequestHeader("User-Agent", it) }
        val publicOk = Build.VERSION.SDK_INT >= 29 ||
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (publicOk) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        else r.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
        val dm = context.getSystemService(DownloadManager::class.java)
        val id = dm.enqueue(r)
        remember(context, id)
        AppMessages.show(context, tr(R.string.downloading_file_to_downloads, "Downloading \"%1\$s\" to Downloads", name))
        null
    }.getOrElse { tr(R.string.couldnt_start_this_download, "Couldn't start this download. Try again, or open the page in your browser.") }

    private fun remember(context: Context, id: Long) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putStringSet(KEY, (p.getStringSet(KEY, emptySet()).orEmpty() + id.toString()).toSet()).apply()
    }

    /** Called for every finished system download; acts only on the ones [save] started. */
    fun onComplete(context: Context, id: Long) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = p.getStringSet(KEY, emptySet()).orEmpty()
        if (id.toString() !in set) return
        p.edit().putStringSet(KEY, (set - id.toString()).toSet()).apply()
        val dm = context.getSystemService(DownloadManager::class.java)
        val (ok, name, mime) = dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return
            Triple(
                c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL,
                c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)).orEmpty(),
                c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)).orEmpty(),
            )
        } ?: return
        if (!ok) { AppMessages.show(context, tr(R.string.file_download_failed, "\"%1\$s\" didn't download", name), AppMessages.Kind.ERROR); return }
        val apk = mime == APK_MIME || name.endsWith(".apk", ignoreCase = true)
        AppMessages.show(context, tr(R.string.file_downloaded, "\"%1\$s\" downloaded", name), AppMessages.Kind.SUCCESS,
            if (apk) tr(R.string.install, "Install") else tr(R.string.open_file, "Open")) { open(context, id, if (apk) APK_MIME else mime) }
    }

    /** Opens a finished download: an APK goes to Android's installer (after the "allow installs" page if needed). */
    fun open(context: Context, id: Long, mime: String) {
        val dm = context.getSystemService(DownloadManager::class.java)
        val uri = dm.getUriForDownloadedFile(id) ?: return
        if (mime == APK_MIME && Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            AppMessages.show(context, tr(R.string.allow_yumeiro_to_install_apps, "Allow Yumeiro to install apps, then tap Install again"))
            runCatching { context.startActivity(dev.asfakul.yumeiro.update.ApkInstaller.unknownSourcesSettingsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }.onFailure {
            AppMessages.show(context, tr(R.string.no_app_opens_this_file, "No app on this device opens this file. It's in Downloads."))
        }
    }
}
