/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.library

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * r39 items 40 / 41: the person's own poster and banner for a title (video, manga or novel). The picture is copied
 * into the profile's folder on the phone, so it shows online and with no connection, and it stays when the source
 * changes its art. Removing it brings back the source's picture.
 */
object TitleArt {
    private const val TAG = "TitleArt"
    private const val DIR = "title_art"
    internal const val MAX_BYTES = 12L * 1024 * 1024

    private val _changes = MutableStateFlow(0)
    /** Bumped on every change, so posters and banners on screen read again. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    fun videoKey(api: String, url: String) = "v|$api|$url"
    fun mangaKey(providerId: String, url: String) = "m|$providerId|$url"
    fun novelKey(pluginId: String, path: String) = "n|$pluginId|$path"

    internal fun hash(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    private fun dir(c: Context) = dev.asfakul.yumeiro.profiles.Profiles.file(c.applicationContext, DIR)
    fun file(c: Context, key: String, banner: Boolean) = File(dir(c), hash(key) + if (banner) ".banner" else ".poster")

    /** The picture to show, or null for the source's own. Call off the main thread. */
    fun uri(c: Context, key: String, banner: Boolean): String? {
        listed(c)
        return file(c, key, banner).takeIf { it.isFile && it.length() > 0 }?.let(::uriOf)
    }

    private fun uriOf(f: File) = Uri.fromFile(f).buildUpon().appendQueryParameter("v", f.lastModified().toString()).build().toString()

    /** Issue #79: per profile, every picture in its folder (file name → uri), read once and after each change. */
    private val pictures = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()

    private fun listed(c: Context): Map<String, String> {
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(c)
        return pictures[profile] ?: relist(c)
    }

    private fun relist(c: Context): Map<String, String> {
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(c)
        val m = dir(c).listFiles { f -> f.isFile && f.length() > 0 && (f.name.endsWith(".poster") || f.name.endsWith(".banner")) }
            ?.associate { it.name to uriOf(it) }.orEmpty()
        pictures[profile] = m
        return m
    }

    /** Issue #79: reads the open profile's pictures ahead (app start), so posters start with the right one. Off main. */
    fun warm(c: Context) { runCatching { listed(c) } }

    /**
     * Issue #79: the picture known without touching the disk, so a poster's first frame is already the right one
     * (no flash of the source's art, no loading shimmer offline). "" = no own picture; null = not read yet.
     */
    fun peek(c: Context, key: String, banner: Boolean): String? {
        val m = pictures[dev.asfakul.yumeiro.profiles.Profiles.currentId(c)] ?: return null
        return m[hash(key) + if (banner) ".banner" else ".poster"] ?: ""
    }

    fun has(c: Context, key: String, banner: Boolean): Boolean = file(c, key, banner).let { it.isFile && it.length() > 0 }

    /** Copies the picked picture [from] in. False when it can't be read, is not a picture, or is too large. */
    suspend fun set(c: Context, key: String, banner: Boolean, from: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val out = file(c, key, banner)
            out.parentFile?.mkdirs()
            val tmp = File(out.path + ".part")
            var total = 0L
            c.contentResolver.openInputStream(from)?.use { input ->
                tmp.outputStream().use { o ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        total += n; if (total > MAX_BYTES) error("too large")
                        o.write(buf, 0, n)
                    }
                }
            } ?: error("can't read")
            if (!isImage(tmp)) { tmp.delete(); error("not a picture") }
            if (!tmp.renameTo(out)) { out.delete(); if (!tmp.renameTo(out)) error("can't save") }
            relist(c)
            _changes.value++
            true
        }.getOrElse { Log.w(TAG, "set: ${it.message}"); File(file(c, key, banner).path + ".part").delete(); false }
    }

    fun clear(c: Context, key: String, banner: Boolean) {
        if (file(c, key, banner).delete()) { runCatching { relist(c) }; _changes.value++ }
    }

    /** PNG, JPEG, WebP, GIF or HEIF/AVIF by its first bytes (pure on the bytes). */
    internal fun isImage(f: File): Boolean = runCatching {
        val b = ByteArray(12); val n = f.inputStream().use { it.read(b) }
        n >= 4 && looksLikeImage(b)
    }.getOrDefault(false)

    internal fun looksLikeImage(b: ByteArray): Boolean {
        fun at(i: Int, s: String) = b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
        return (b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()) ||
            (b.size >= 4 && b[0] == 0x89.toByte() && at(1, "PNG")) || at(0, "GIF8") ||
            (at(0, "RIFF") && at(8, "WEBP")) || at(4, "ftyp")
    }
}
