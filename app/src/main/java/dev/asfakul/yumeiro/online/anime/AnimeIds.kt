/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.anime

import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_ANIMEIDS_HOT_1 = Regex("""\s*[(\[][^)\]]*(dub|sub|uncensored|\d{3,4}p)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val RX_ANIMEIDS_HOT_2 = Regex("""\s+(dub|dubbed|sub|subbed)$""", RegexOption.IGNORE_CASE)

/**
 * MyAnimeList / AniList ids for an anime title: from the extension when it provides them,
 * otherwise found once through AniList's public search by title and year.
 */
object AnimeIds {
    data class Ids(val anilist: Int?, val mal: Int?, val episodes: Int?)

    private val cache = ConcurrentHashMap<String, Ids>()

    fun isAnime(d: OnlineDetail): Boolean =
        d.kind == OnlineKind.ANIME || d.malId != null || d.aniListId != null || d.type.contains("anime", true) || d.type.equals("OVA", true)

    fun of(client: OkHttpClient, d: OnlineDetail): Ids? {
        if (!isAnime(d)) return null
        if (d.malId != null && d.aniListId != null) return Ids(d.aniListId, d.malId, null)
        val key = "${d.api}|${d.url}"
        cache[key]?.let { return it }
        // IG-9: a failed lookup (offline, 429, 5xx) throws, so AnimeSync retries the trackers later.
        // Before, it was caught here and the episode was silently skipped. Only "no such anime" is null.
        // When the extension already gave the MAL id, MAL and Kitsu still go ahead (not cached).
        val found = try {
            if (d.aniListId != null) byAniListId(client, d.aniListId) else search(client, cleanTitle(d.name), d.year)
        } catch (e: Exception) {
            if (d.malId != null) return Ids(null, d.malId, null)
            throw e
        }
        val ids = Ids(found?.anilist ?: d.aniListId, d.malId ?: found?.mal, found?.episodes)
        if (ids.anilist != null || ids.mal != null) cache[key] = ids
        return ids.takeIf { it.anilist != null || it.mal != null }
    }

    /** AniList id for a bookmarked title (no detail page loaded), or null. Network call. */
    fun aniListIdForTitle(client: OkHttpClient, name: String): Int? =
        runCatching { search(client, cleanTitle(name), null)?.anilist }.getOrNull()

    /**
     * IG-6: AniList id for [name], or null when AniList has no such anime. Unlike
     * [aniListIdForTitle], a failure (offline, HTTP 429/5xx, unreadable answer) throws, so a caller
     * that caches the answer never stores a failure as "not anime". Network call.
     */
    fun aniListIdOrThrow(client: OkHttpClient, name: String): Int? {
        val q = "query(\$s:String){Page(perPage:5){media(search:\$s,type:ANIME){id}}}"
        val body = JSONObject().put("query", q).put("variables", JSONObject().put("s", cleanTitle(name))).toString()
        val o = client.newCall(Request.Builder().url("https://graphql.anilist.co").post(body.toRequestBody(JSON)).header("Accept", "application/json").build())
            .execute().use { r -> if (!r.isSuccessful) throw java.io.IOException("AniList HTTP ${r.code}"); JSONObject(r.body.string()) }
        val media = o.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: throw java.io.IOException("AniList: no data")
        return media.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }
    }

    /**
     * r37 item 22: the MyAnimeList id for a download's saved query (AniList id, else title + year), for intro /
     * outro times of a downloaded episode. Network call; a failure throws (the worker tries again next run).
     */
    fun malFor(client: OkHttpClient, name: String, year: Int?, aniListId: Int?): Int? =
        (if (aniListId != null) byAniListId(client, aniListId) else search(client, cleanTitle(name), year))?.mal

    /** Strips "(Dub)", "Season 2 [1080p]" style suffixes extensions add. */
    internal fun cleanTitle(name: String): String = name
        .replace(RX_ANIMEIDS_HOT_1, "")
        .replace(RX_ANIMEIDS_HOT_2, "")
        .trim()

    private fun search(client: OkHttpClient, title: String, year: Int?): Ids? {
        val q = "query(\$s:String,\$y:Int){Page(perPage:5){media(search:\$s,type:ANIME,seasonYear:\$y){id idMal episodes}}}"
        val vars = JSONObject().put("s", title).apply { if (year != null) put("y", year) }
        var media = AniList.graphqlOrThrow(client, q, vars, null)?.optJSONObject("Page")?.optJSONArray("media")
        if ((media == null || media.length() == 0) && year != null) {
            media = AniList.graphqlOrThrow(client, q, JSONObject().put("s", title), null)?.optJSONObject("Page")?.optJSONArray("media")
        }
        val m = media?.optJSONObject(0) ?: return null
        return Ids(m.optInt("id").takeIf { it > 0 }, m.optInt("idMal").takeIf { it > 0 }, m.optInt("episodes").takeIf { it > 0 })
    }

    private fun byAniListId(client: OkHttpClient, id: Int): Ids? {
        val m = AniList.graphqlOrThrow(client, "query(\$id:Int){Media(id:\$id){id idMal episodes}}", JSONObject().put("id", id), null)?.optJSONObject("Media") ?: return null
        return Ids(m.optInt("id").takeIf { it > 0 }, m.optInt("idMal").takeIf { it > 0 }, m.optInt("episodes").takeIf { it > 0 })
    }

    internal val JSON = "application/json".toMediaType()
    internal fun post(client: OkHttpClient, url: String, body: String, token: String?): JSONObject? {
        val b = Request.Builder().url(url).post(body.toRequestBody(JSON)).header("Accept", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return client.newCall(b.build()).execute().use { r -> if (!r.isSuccessful) null else JSONObject(r.body.string()) }
    }

    /** HTTP status of a failed call, so callers can tell a rejected token (401) from a transient failure. */
    class HttpError(val code: Int) : java.io.IOException("HTTP $code")

    /**
     * ADR-030 rule 1: like [post], but only 404 means "not found" (null). Any other non-2xx throws [HttpError];
     * network errors throw as usual.
     */
    internal fun postOrThrow(client: OkHttpClient, url: String, body: String, token: String?): JSONObject? {
        val b = Request.Builder().url(url).post(body.toRequestBody(JSON)).header("Accept", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return client.newCall(b.build()).execute().use { r ->
            when {
                r.isSuccessful -> JSONObject(r.body.string())
                r.code == 404 -> null
                else -> throw HttpError(r.code)
            }
        }
    }
}
