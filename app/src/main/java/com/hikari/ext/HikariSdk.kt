/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 *
 * R28 item 19: the binary interface a Hikari `.hiki` extension links against, so Yumeiro can load one
 * as a normal source. Only the public names, field orders and signatures are matched (needed for
 * the compiled extension to resolve them); every body here is Yumeiro's own: networking goes
 * through Yumeiro's shared client and settings, rendered pages through Yumeiro's WebView helper.
 * Nothing from Hikari's implementation is used. Package and member names must not change: R8
 * keeps them (proguard-rules.pro) and extensions refer to them by name.
 */
package com.hikari.ext

import org.json.JSONObject

enum class HikariMediaType { MOVIE, SERIES, UNKNOWN }

data class HikariCatalog(
    val id: String,
    val name: String,
    val type: HikariMediaType,
    val rawType: String = "",
)

data class HikariMedia(
    val id: String,
    val title: String,
    val type: HikariMediaType,
    val posterUrl: String? = null,
    val year: Int? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val backdropUrl: String? = null,
    val rawType: String = "",
)

data class HikariEpisode(
    val number: Int,
    val id: String,
    val name: String? = null,
    val image: String? = null,
    val season: Int = 1,
)

data class HikariSubtitle(val lang: String, val url: String)

data class HikariStream(
    val name: String,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<HikariSubtitle> = emptyList(),
    val isM3u8: Boolean = false,
    val isMpd: Boolean = false,
    val isTorrent: Boolean = false,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val trackers: List<String> = emptyList(),
    val ytId: String? = null,
    val externalUrl: Boolean = false,
)

/** What an extension's main class implements. */
interface HikariProvider {
    val id: String
    val name: String
    val mainUrl: String
    val description: String get() = ""
    val version: Int get() = 1
    val iconUrl: String? get() = null
    val tvTypes: Set<HikariMediaType>

    fun catalogs(): List<HikariCatalog> = emptyList()
    suspend fun getCatalog(catalog: HikariCatalog, page: Int): List<HikariMedia> = emptyList()
    suspend fun search(query: String, page: Int): List<HikariMedia> = emptyList()
    suspend fun getMeta(media: HikariMedia): HikariMedia = media
    suspend fun getEpisodes(media: HikariMedia): List<HikariEpisode>? = null
    suspend fun getStreams(media: HikariMedia, episode: HikariEpisode?): List<HikariStream>
}

/** A request a page made that matched what the extension asked to capture. */
data class HikariWebViewResult(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

/** Status, final url and body of one request. */
data class HikariResponse(
    val status: Int,
    val url: String,
    val body: String? = null,
)

/** Networking for extensions, on Yumeiro's shared client (DNS, proxy and cookie settings apply). */
object HikariNet {
    val browserHeaders: Map<String, String> = mapOf(
        "User-Agent" to dev.asfakul.yumeiro.sources.ecosystem.HikariHost.UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
    )

    suspend fun getString(url: String, headers: Map<String, String> = emptyMap()): String? =
        dev.asfakul.yumeiro.sources.ecosystem.HikariHost.text("GET", url, headers, null, null)

    suspend fun postString(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
        contentType: String = "application/json; charset=utf-8",
    ): String? = dev.asfakul.yumeiro.sources.ecosystem.HikariHost.text("POST", url, headers, body, contentType)

    suspend fun postJson(
        url: String,
        body: JSONObject,
        headers: Map<String, String> = emptyMap(),
    ): JSONObject? = postString(url, body.toString(), headers)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun base64Decode(s: String): ByteArray? = runCatching { android.util.Base64.decode(s, android.util.Base64.DEFAULT) }.getOrNull()

    fun base64Encode(bytes: ByteArray): String = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)

    suspend fun getStringSmart(url: String, headers: Map<String, String> = emptyMap()): String? {
        val plain = getString(url, headers)
        if (plain != null && !dev.asfakul.yumeiro.sources.ecosystem.HikariHost.looksBlocked(plain)) return plain
        return getStringRendered(url) ?: plain
    }

    suspend fun getStringRendered(url: String, timeoutMs: Long = 25_000): String? =
        dev.asfakul.yumeiro.sources.ecosystem.HikariHost.rendered(url, timeoutMs)

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject? =
        getString(url, headers)?.let { runCatching { JSONObject(it) }.getOrNull() }

    suspend fun getBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray? =
        dev.asfakul.yumeiro.sources.ecosystem.HikariHost.bytes(url, headers)

    suspend fun fetch(url: String, headers: Map<String, String> = emptyMap()): HikariResponse? =
        dev.asfakul.yumeiro.sources.ecosystem.HikariHost.response(url, headers)

    suspend fun resolveWithWebView(
        url: String,
        capture: Regex,
        additional: List<Regex> = emptyList(),
        timeoutMs: Long = 60_000,
        script: String? = null,
    ): List<HikariWebViewResult> = dev.asfakul.yumeiro.sources.ecosystem.HikariHost.capture(url, capture, additional, timeoutMs, script)
}
