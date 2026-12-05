/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

/** r36 B8: files that are not videos (fail-before seam: every download still goes to the video downloader). */
object WebFiles {
    const val APK_MIME = "application/vnd.android.package-archive"
    fun isFile(mimeType: String?, fileName: String, url: String): Boolean = false
    fun mimeFor(mimeType: String?, fileName: String): String = mimeType ?: "video/mp4"
    fun nameFor(fileName: String, mimeType: String?): String = fileName
}
