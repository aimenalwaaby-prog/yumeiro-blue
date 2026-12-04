/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.online.OnlineDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Issue #62: a downloaded title keeps its title page offline. The details (plot, year, genres, score, rating) and
 * its poster and backdrop images are saved on the phone, so the Library's Downloaded shelf and the offline title
 * page look like the online page with no network.
 *
 * Saved when a title page with downloads is open, when episodes are queued, and fetched once from the source for
 * older downloads the first time their offline page opens online. One small JSON file and up to two images per
 * title, under filesDir/offline_meta; deleted with the title's last download.
 */
object OfflineMeta {
    private const val TAG = "YuOfflineMeta"
    private const val DIR = "offline_meta"
    private const val MAX_IMAGE_BYTES = 4L * 1024 * 1024

    data class Meta(
        val api: String, val titleUrl: String, val name: String, val type: String?, val plot: String?, val year: Int?,
        val tags: List<String>, val score: Double?, val contentRating: String?, val durationMin: Int?,
        val posterUrl: String?, val backgroundUrl: String?, val savedAt: Long,
    )

    /** The title's file name: a hash of source and title link (pure; unit-tested). */
    fun key(api: String, titleUrl: String): String =
        MessageDigest.getInstance("SHA-256").digest("$api|$titleUrl".toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    fun fromDetail(d: OnlineDetail, now: Long = System.currentTimeMillis()) = Meta(
        d.api, d.url, d.name, d.type.takeIf { it.isNotBlank() }, d.plot?.takeIf { it.isNotBlank() }, d.year, d.tags, d.score,
        d.contentRating, d.durationMin, d.posterUrl, d.backgroundUrl, now,
    )

    fun toJson(m: Meta): String = JSONObject().apply {
        put("api", m.api); put("titleUrl", m.titleUrl); put("name", m.name); put("savedAt", m.savedAt)
        m.type?.let { put("type", it) }; m.plot?.let { put("plot", it) }; m.year?.let { put("year", it) }
        put("tags", JSONArray(m.tags)); m.score?.let { put("score", it) }; m.contentRating?.let { put("contentRating", it) }
        m.durationMin?.let { put("durationMin", it) }; m.posterUrl?.let { put("posterUrl", it) }; m.backgroundUrl?.let { put("backgroundUrl", it) }
    }.toString()

    fun fromJson(s: String): Meta? = runCatching {
        val o = JSONObject(s)
        fun str(k: String) = if (o.has(k) && !o.isNull(k)) o.getString(k).takeIf { it.isNotBlank() } else null
        Meta(
            o.getString("api"), o.getString("titleUrl"), o.getString("name"), str("type"), str("plot"),
            if (o.has("year")) o.getInt("year") else null,
            o.optJSONArray("tags")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(),
            if (o.has("score")) o.getDouble("score") else null, str("contentRating"),
            if (o.has("durationMin")) o.getInt("durationMin") else null, str("posterUrl"), str("backgroundUrl"), o.optLong("savedAt"),
        )
    }.getOrNull()

    private fun dir(ctx: Context) = File(ctx.filesDir, DIR)
    private fun jsonFile(ctx: Context, api: String, url: String) = File(dir(ctx), key(api, url) + ".json")
    /** The saved poster or backdrop for a title, if it was saved. */
    fun imageFile(ctx: Context, api: String, url: String, backdrop: Boolean = false): File =
        File(dir(ctx), key(api, url) + if (backdrop) ".bg" else ".poster")

    /** Saved details of a title, or null. Call off the main thread. */
    fun get(ctx: Context, api: String, titleUrl: String): Meta? =
        jsonFile(ctx, api, titleUrl).takeIf { it.isFile }?.let { f -> runCatching { fromJson(f.readText()) }.getOrNull() }

    /** An image to show: the saved copy when there is one, else the web link. */
    fun imageOrUrl(ctx: Context, api: String, titleUrl: String, url: String?, backdrop: Boolean = false): String? =
        imageFile(ctx, api, titleUrl, backdrop).takeIf { it.isFile && it.length() > 0 }?.let { android.net.Uri.fromFile(it).toString() } ?: url

    /** Saves [d]'s details and images (only refreshed once a day). Call off the main thread; never throws. */
    fun save(ctx: Context, d: OnlineDetail, headers: Map<String, String> = d.posterHeaders) {
        runCatching {
            val f = jsonFile(ctx, d.api, d.url)
            val old = get(ctx, d.api, d.url)
            if (old != null && System.currentTimeMillis() - old.savedAt < 86_400_000L &&
                imageFile(ctx, d.api, d.url).isFile) return
            dir(ctx).mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(toJson(fromDetail(d))); tmp.renameTo(f)
            d.posterUrl?.let { saveImage(ctx, it, headers, imageFile(ctx, d.api, d.url)) }
            d.backgroundUrl?.let { saveImage(ctx, it, headers, imageFile(ctx, d.api, d.url, backdrop = true)) }
        }.onFailure { Log.w(TAG, "save ${d.name}", it) }
    }

    private fun saveImage(ctx: Context, url: String, headers: Map<String, String>, to: File) {
        if (!url.startsWith("http")) return
        val req = okhttp3.Request.Builder().url(url).apply { headers.forEach { (k, v) -> runCatching { header(k, v) } } }.build()
        dev.asfakul.yumeiro.network.NetworkClient.get(ctx).newCall(req).execute().use { r ->
            val body = r.body ?: return
            if (!r.isSuccessful || body.contentLength() > MAX_IMAGE_BYTES) return
            val bytes = body.byteStream().use { it.readNBytesCompat(MAX_IMAGE_BYTES.toInt() + 1) }
            if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return
            val tmp = File(to.parentFile, to.name + ".tmp"); tmp.writeBytes(bytes); tmp.renameTo(to)
        }
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(16 * 1024); var total = 0
        while (total < max) { val n = read(buf, 0, minOf(buf.size, max - total)); if (n < 0) break; out.write(buf, 0, n); total += n }
        return out.toByteArray()
    }

    /**
     * The details for an older download with none saved: loaded once from its source (when online) and saved.
     * Returns what is saved afterwards (null offline or when the source can't load it).
     */
    suspend fun ensure(ctx: Context, api: String, titleUrl: String): Meta? = withContext(Dispatchers.IO) {
        get(ctx, api, titleUrl)?.let { return@withContext it }
        val provider = runCatching {
            dev.asfakul.yumeiro.online.ExtensionManager.ensureLoaded(ctx)
            dev.asfakul.yumeiro.online.ExtensionManager.provider(api)
        }.getOrNull() ?: return@withContext null
        val d = kotlinx.coroutines.withTimeoutOrNull(20_000) {
            runCatching { dev.asfakul.yumeiro.online.OnlineRepository.load(provider, titleUrl) }.getOrNull()
        } ?: return@withContext null
        save(ctx, d); get(ctx, api, titleUrl)
    }

    /** True when no download of the title is left (vault ones count), so its saved details can go (pure). */
    fun orphaned(remaining: List<OnlineDownloads.Item>, api: String, titleUrl: String): Boolean =
        remaining.none { it.api == api && it.titleUrl == titleUrl }

    /** Removes a title's saved details once none of its downloads are left. Call off the main thread. */
    fun forget(ctx: Context, api: String, titleUrl: String) {
        runCatching {
            jsonFile(ctx, api, titleUrl).delete(); imageFile(ctx, api, titleUrl).delete(); imageFile(ctx, api, titleUrl, true).delete()
        }
    }
}
