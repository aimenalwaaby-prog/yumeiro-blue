/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.addons

import android.content.Context
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * r37 item 30: "Discover lists" — open-source blocklist repositories on GitHub, most-starred first (GitHub topics
 * filterlist, adblock-list and hosts-file), and the list files inside one of them, so a list can be added
 * without typing its address. Uses GitHub's public API (no account); its hourly limit is reported as an error.
 */
object BlocklistDiscovery {
    data class Repo(val fullName: String, val description: String, val stars: Int, val licence: String, val branch: String)
    data class Entry(val name: String, val path: String, val dir: Boolean, val size: Long, val rawUrl: String?)

    private val TOPICS = listOf("filterlist", "adblock-list", "hosts-file")
    private const val API = "https://api.github.com"
    /** A list file the browser can use: text lists and hosts files, within the download limit. */
    private const val MAX_FILE = 8L * 1024 * 1024
    private val LIST_ENDINGS = listOf(".txt", ".hosts", ".list", "hosts")

    /** Pure: the search answer → repos (unique, most-starred first). Unit-tested. */
    fun parseRepos(pages: List<String>): List<Repo> = pages.flatMap { body ->
        val items = runCatching { JSONObject(body).getJSONArray("items") }.getOrNull() ?: JSONArray()
        (0 until items.length()).map { items.getJSONObject(it) }.map { o ->
            Repo(o.getString("full_name"), o.optString("description").takeIf { it != "null" }.orEmpty(), o.optInt("stargazers_count"),
                o.optJSONObject("license")?.optString("spdx_id")?.takeIf { it.isNotEmpty() && it != "NOASSERTION" && it != "null" }.orEmpty(),
                o.optString("default_branch", "main"))
        }
    }.distinctBy { it.fullName.lowercase() }.sortedByDescending { it.stars }

    /** Pure: a folder listing → folders and list files (others left out). Unit-tested. */
    fun parseEntries(body: String): List<Entry> {
        val a = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
            val name = o.optString("name"); val type = o.optString("type"); val size = o.optLong("size")
            when {
                name.startsWith('.') -> null
                type == "dir" -> Entry(name, o.optString("path"), true, 0, null)
                type == "file" && size in 1..MAX_FILE && LIST_ENDINGS.any { name.lowercase().endsWith(it) } ->
                    Entry(name, o.optString("path"), false, size, o.optString("download_url").takeIf { it.startsWith("https://") })
                else -> null
            }
        }.sortedWith(compareBy({ !it.dir }, { it.name.lowercase() }))
    }

    private fun get(c: Context, url: String): String =
        NetworkClient.get(c).newCall(Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
            if (r.code == 403 || r.code == 429) error("GitHub's hourly limit was reached. Try again later")
            if (!r.isSuccessful) error("HTTP ${r.code}")
            r.body.string()
        }

    suspend fun search(c: Context): Result<List<Repo>> = withContext(Dispatchers.IO) {
        runCatching {
            parseRepos(TOPICS.map { t -> get(c, "$API/search/repositories?q=topic:$t&sort=stars&order=desc&per_page=15") }).take(40)
        }
    }

    suspend fun files(c: Context, repo: String, path: String = ""): Result<List<Entry>> = withContext(Dispatchers.IO) {
        runCatching { parseEntries(get(c, "$API/repos/$repo/contents/" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") })) }
    }
}
