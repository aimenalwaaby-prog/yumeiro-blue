/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * r39 item 38: the whole title page of a manga with saved chapters (details and the full chapter list), kept with
 * the downloads. With no connection, or with the source removed, the title page shows every chapter as online;
 * the saved ones open, the others say to connect. Refreshed every time the page loads online.
 */
object MangaOfflineBook {
    private const val TAG = "MangaOfflineBook"
    private const val DIR = "manga_offline_books"

    data class Book(val details: MangaDetails, val chapters: List<MangaChapter>)

    private fun file(c: Context, providerId: String, url: String) = File(File(c.applicationContext.filesDir, DIR),
        "t_" + MessageDigest.getInstance("SHA-256").digest("$providerId|$url".toByteArray()).take(12).joinToString("") { "%02x".format(it) } + ".json")

    /** Keeps [details] + [chapters]. Call off the main thread; never throws. */
    fun save(c: Context, details: MangaDetails, chapters: List<MangaChapter>) {
        if (chapters.isEmpty()) return
        runCatching {
            val f = file(c, details.providerId, details.url); f.parentFile?.mkdirs()
            val tmp = File(f.path + ".part"); tmp.writeText(encode(Book(details, chapters)))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }.onFailure { Log.w(TAG, "save", it) }
    }

    fun get(c: Context, providerId: String, url: String): Book? =
        file(c, providerId, url).takeIf { it.isFile }?.let { f -> runCatching { decode(f.readText()) }.getOrNull() }

    fun delete(c: Context, providerId: String, url: String) { file(c, providerId, url).delete() }

    internal fun encode(b: Book): String {
        val d = b.details
        return JSONObject().put("p", d.providerId).put("u", d.url).put("t", d.title).put("c", d.cover.orEmpty()).put("a", d.author.orEmpty())
            .put("d", d.description.orEmpty()).put("g", JSONArray(d.genres)).put("s", d.status.orEmpty())
            .put("ch", JSONArray().also { a -> b.chapters.forEach { ch ->
                a.put(JSONObject().put("u", ch.url).put("n", ch.name).put("no", ch.number.toDouble()).put("at", ch.dateUpload).put("sc", ch.scanlator.orEmpty()))
            } }).toString()
    }

    internal fun decode(s: String): Book? = runCatching {
        val o = JSONObject(s)
        fun str(k: String) = o.optString(k).ifBlank { null }
        val g = o.optJSONArray("g")
        val d = MangaDetails(o.getString("p"), o.getString("u"), o.optString("t"), str("c"), str("a"), str("d"),
            g?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(), str("s"))
        val arr = o.optJSONArray("ch") ?: JSONArray()
        val chapters = (0 until arr.length()).map { i -> arr.getJSONObject(i).let { c ->
            MangaChapter(c.getString("u"), c.optString("n"), c.optDouble("no", -1.0).toFloat(), c.optLong("at"), c.optString("sc").ifBlank { null })
        } }
        Book(d, chapters)
    }.getOrNull()
}
