/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.subtitles

import dev.asfakul.yumeiro.l10n.WorldLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_FREESUBS_ROW = Regex("""<tr>\s*<td>\s*<a href="(subs/[^"]+\.html)"[^>]*>([\s\S]*?)</a>([\s\S]*?)</tr>""")
private val RX_FREESUBS_DOWNLOADS = Regex("""Downloads</span><span class="sub-table__metric-value">(\d+)""")
private val RX_FREESUBS_FROM = Regex("""\(translated from ([A-Za-z ()]+?)\)""")
private val RX_FREESUBS_FILE = Regex("""<a id="download_([A-Za-z-]+)"[^>]*href="([^"]+)"""")
private val RX_FREESUBS_TAGS = Regex("<[^>]*>")
private val RX_FREESUBS_SXE = Regex("""(?i)\bs(\d{1,2})\s*e(\d{1,4})\b""")
private val RX_FREESUBS_WORD = Regex("[^\\p{L}\\p{N}]+")

/**
 * R28 item 51: subtitle sites that need no key, so every user gets results in every language
 * without signing up anywhere. Results from these sites are direct subtitle-file links.
 *
 * - OpenSubtitles v3: the public Stremio index of OpenSubtitles (by IMDb id, every language in one answer,
 *   files served as UTF-8).
 * - SubtitleCat: release-name search; most files are machine translations of one original, so those are
 *   marked [SubtitleHit.machine] and can be hidden with a filter.
 */
object FreeSubtitles {
    const val OS_V3 = "OpenSubtitles v3"
    const val SUBTITLECAT = "SubtitleCat"
    val NAMES = listOf(OS_V3, SUBTITLECAT)

    private const val OS_V3_BASE = "https://opensubtitles-v3.strem.io"
    private const val CAT_BASE = "https://www.subtitlecat.com"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) Yumeiro"

    private fun get(client: OkHttpClient, url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "*/*").build()
        return client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else throw IllegalStateException("HTTP ${r.code}") }
    }

    // region OpenSubtitles v3

    fun osV3Url(imdbId: String, season: Int?, episode: Int?): String {
        val id = imdbId.trim()
        return if (season != null && episode != null) "$OS_V3_BASE/subtitles/series/$id:$season:$episode.json"
        else "$OS_V3_BASE/subtitles/movie/$id.json"
    }

    /** Parses the index's `{subtitles:[{id,url,lang,subtitleFileName,movieReleaseName}]}` answer. */
    fun parseOsV3(body: String): List<SubtitleHit> {
        val arr = runCatching { JSONObject(body).optJSONArray("subtitles") }.getOrNull() ?: return emptyList()
        val out = ArrayList<SubtitleHit>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (!url.startsWith("https://")) continue
            val file = o.optString("subtitleFileName").ifBlank { o.optString("movieReleaseName") }
            val lower = file.lowercase()
            out += SubtitleHit(
                provider = OS_V3, id = o.optString("id").ifBlank { url.substringAfterLast('/') },
                language = WorldLanguages.fromIso3(o.optString("lang")),
                release = file.substringBeforeLast('.').ifBlank { file }.ifBlank { o.optString("movieReleaseName") },
                hearingImpaired = ".hi." in lower || "sdh" in lower || "hearing" in lower,
                url = url, format = file.substringAfterLast('.', "srt").lowercase().take(4),
            )
        }
        return out
    }

    suspend fun searchOsV3(client: OkHttpClient, imdbId: String?, season: Int?, episode: Int?): List<SubtitleHit> = withContext(Dispatchers.IO) {
        if (imdbId.isNullOrBlank() || !imdbId.startsWith("tt")) return@withContext emptyList()
        parseOsV3(get(client, osV3Url(imdbId, season, episode)) ?: "")
    }

    // endregion

    // region SubtitleCat

    data class CatRelease(val href: String, val name: String, val downloads: Int, val original: String?)

    private fun clean(html: String): String = RX_FREESUBS_TAGS.replace(html, " ")
        .replace("&amp;", "&").replace("&nbsp;", " ").replace("&#39;", "'").replace("&quot;", "\"").trim()

    /** Release rows of a SubtitleCat search page; [original] is the language the file was written in, when it says. */
    fun parseCatSearch(html: String): List<CatRelease> = RX_FREESUBS_ROW.findAll(html).map { m ->
        val rest = m.groupValues[3]
        CatRelease(
            href = m.groupValues[1], name = clean(m.groupValues[2]),
            downloads = RX_FREESUBS_DOWNLOADS.find(rest)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
            original = RX_FREESUBS_FROM.find(rest)?.groupValues?.get(1)?.trim(),
        )
    }.distinctBy { it.href }.toList()

    /** Keeps releases whose name has every word of [title] (and the episode when one is asked for). */
    fun matches(release: String, title: String, season: Int?, episode: Int?): Boolean {
        val words = title.lowercase().split(RX_FREESUBS_WORD).filter { it.length >= 2 }
        val name = release.lowercase()
        val nameWords = name.split(RX_FREESUBS_WORD).toSet()
        if (!words.all { it in nameWords }) return false
        if (season == null || episode == null) return true
        val sxe = RX_FREESUBS_SXE.find(name) ?: return false
        return sxe.groupValues[1].toInt() == season && sxe.groupValues[2].toInt() == episode
    }

    /** The two-letter code for SubtitleCat's "translated from Portuguese (Brazilian)" note. */
    fun originalCode(original: String?): String? {
        val o = original?.trim()?.lowercase() ?: return null
        if (o.startsWith("portuguese") && "brazil" in o) return "pt-br"
        return WorldLanguages.codes.firstOrNull { WorldLanguages.englishName(it).lowercase() == o.substringBefore('(').trim() }
    }

    /** One release page's files: language → absolute https URL. */
    fun parseCatPage(html: String, release: CatRelease): List<SubtitleHit> {
        val orig = originalCode(release.original)
        return RX_FREESUBS_FILE.findAll(html).mapNotNull { m ->
            val path = m.groupValues[2]
            if (!path.endsWith(".srt", true) && !path.endsWith(".ass", true) && !path.endsWith(".vtt", true)) return@mapNotNull null
            val abs = if (path.startsWith("http")) path else CAT_BASE + "/" + path.trimStart('/')
            val url = abs.replace(" ", "%20").toHttpUrlOrNull()?.toString() ?: return@mapNotNull null
            if (!url.startsWith("https://")) return@mapNotNull null
            val lang = WorldLanguages.canonical(m.groupValues[1]).let { if (m.groupValues[1].equals("pt-BR", true)) "pt-br" else it }
            SubtitleHit(
                provider = SUBTITLECAT, id = url.substringAfterLast('/'), language = lang, release = release.name,
                downloads = release.downloads, url = url, format = url.substringAfterLast('.').lowercase(),
                machine = orig == null || orig != lang,
            )
        }.distinctBy { it.url }.toList()
    }

    suspend fun searchCat(client: OkHttpClient, title: String, season: Int?, episode: Int?): List<SubtitleHit> = withContext(Dispatchers.IO) {
        val t = title.trim()
        if (t.length < 2) return@withContext emptyList()
        val q = if (season != null && episode != null) "$t s${season.toString().padStart(2, '0')}e${episode.toString().padStart(2, '0')}" else t
        val html = get(client, "$CAT_BASE/index.php?search=" + java.net.URLEncoder.encode(q, "UTF-8")) ?: return@withContext emptyList()
        val releases = parseCatSearch(html).filter { matches(it.name, t, season, episode) }
            .sortedByDescending { it.downloads }.take(3)
        coroutineScope {
            releases.map { r -> async { runCatching { parseCatPage(get(client, "$CAT_BASE/" + r.href) ?: "", r) }.getOrDefault(emptyList()) } }
                .awaitAll().flatten()
        }
    }

    // endregion

    // region IMDb id

    /** The best IMDb id in an IMDb suggestion answer (`d:[{id,l,y,q}]`) for [title] / [year]. */
    fun pickImdb(body: String, title: String, year: Int?, series: Boolean?): String? {
        val arr = runCatching { JSONObject(body).optJSONArray("d") }.getOrNull() ?: return null
        val want = title.trim().lowercase()
        var best: String? = null
        var bestScore = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (!id.startsWith("tt")) continue
            val label = o.optString("l").trim().lowercase()
            var score = when {
                label == want -> 50
                want.length >= 4 && (label.startsWith(want) || want.startsWith(label)) -> 15
                else -> continue
            }
            if (year != null && o.optInt("y") == year) score += 30
            val tv = o.optString("q").contains("TV", ignoreCase = true)
            if (series != null && tv == series) score += 10
            score += (20 - i).coerceAtLeast(0) // IMDb ranks popular titles first
            if (score > bestScore) { bestScore = score; best = id }
        }
        return best
    }

    /** Looks the title up on IMDb's public suggestion service (no key) when the source gave no IMDb id. */
    suspend fun imdbFor(client: OkHttpClient, title: String, year: Int?, series: Boolean?): String? = withContext(Dispatchers.IO) {
        val t = title.trim()
        if (t.length < 2) return@withContext null
        val first = t.first().lowercaseChar().takeIf { it in 'a'..'z' } ?: 'x'
        val body = runCatching {
            get(client, "https://v3.sg.media-imdb.com/suggestion/$first/" + java.net.URLEncoder.encode(t.lowercase(), "UTF-8").replace("+", "%20") + ".json")
        }.getOrNull() ?: return@withContext null
        pickImdb(body, t, year, series)
    }

    // endregion
}
