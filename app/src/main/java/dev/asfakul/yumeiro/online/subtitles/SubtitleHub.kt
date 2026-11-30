/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.subtitles

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.InputStream

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_SUBTITLEHUB_1 = Regex("[^A-Za-z0-9_-]")

internal object SubtitleNet {
    fun readCapped(input: InputStream, max: Long): ByteArray = input.use { s ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = s.read(buf); if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw IllegalStateException("Subtitle archive too large")
        }
        out.toByteArray()
    }

    /**
     * True when a request to [url] may carry the user's API key for [domain]: HTTPS and the host is
     * [domain] or one of its subdomains (OpenSubtitles VIP and SubSource CDN hops stay on the site).
     */
    fun keyAllowed(url: HttpUrl, domain: String): Boolean =
        url.isHttps && (url.host.equals(domain, ignoreCase = true) || url.host.endsWith(".$domain", ignoreCase = true))

    /**
     * [client] with a network interceptor that removes [header] from every hop that leaves [domain]
     * or drops to plain HTTP. OkHttp only strips `Authorization` on a cross-host redirect; custom key
     * headers (`Api-Key`, `X-API-Key`) are otherwise resent to wherever a redirect points. Shares the
     * caller's connection pool and dispatcher, so it is cheap per call.
     */
    fun keyScoped(client: OkHttpClient, header: String, domain: String): OkHttpClient =
        client.newBuilder().addNetworkInterceptor(KeyScope(header) { keyAllowed(it, domain) }).build()

    /** Network interceptor: each hop (first request and every redirect) keeps [header] only if [allowed]. */
    internal class KeyScope(private val header: String, private val allowed: (HttpUrl) -> Boolean) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val r = chain.request()
            if (r.header(header) == null || allowed(r.url)) return chain.proceed(r)
            return chain.proceed(r.newBuilder().removeHeader(header).build())
        }
    }
}

/**
 * Searches the keyless subtitle sites (OpenSubtitles v3, SubtitleCat) and every site the user has a free
 * key for (OpenSubtitles.com, SubDL, SubSource) at once and merges the results. One site failing (bad key, limit reached) never hides the others.
 */
object SubtitleHub {
    data class Outcome(val hits: List<SubtitleHit>, val errors: Map<String, String>, val providers: List<String>)

    /** Sites that need the user's free key; only those with a key are searched. */
    fun configured(): List<String> = buildList {
        if (OpenSubtitles.available()) add("OpenSubtitles")
        if (SubDL.available()) add(SubDL.NAME)
        if (SubSource.available()) add(SubSource.NAME)
    }

    /** R28 item 51: every site searched now: the keyless ones always, the keyed ones when set up. */
    fun all(): List<String> = (keylessForTest ?: FreeSubtitles.NAMES) + configured()

    /** Device tests that serve their own subtitle site set this to emptyList() so the public keyless sites stay out. */
    @Volatile internal var keylessForTest: List<String>? = null

    /** Pass as `language` to get every language the sites have. */
    const val ALL_LANGUAGES = "all"

    /** No site may hold the list up longer than this; a slow site is reported, the rest still show. */
    private const val SITE_TIMEOUT_MS = 12_000L

    /**
     * Searches every site at once. [language] is a Yumeiro code or [ALL_LANGUAGES]; keyed sites that need one
     * language get [fallbackLanguage] for an all-languages search. Without an IMDb id the title is looked up
     * on IMDb first (keyless sites search by id).
     */
    suspend fun search(client: OkHttpClient, title: String, imdbId: String?, season: Int?, episode: Int?, language: String,
                       tmdbId: Int? = null, year: Int? = null, fallbackLanguage: String = "en"): Outcome = coroutineScope {
        val everyLang = language.equals(ALL_LANGUAGES, ignoreCase = true) || language.isBlank()
        val keyedLang = if (everyLang) fallbackLanguage else language
        val providers = all()
        val imdb = async(Dispatchers.IO) {
            imdbId?.takeIf { it.startsWith("tt") } ?: runCatching { FreeSubtitles.imdbFor(client, title, year, season != null) }.getOrNull()
        }
        val jobs = providers.map { p ->
            async(Dispatchers.IO) {
                p to runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(SITE_TIMEOUT_MS) {
                        when (p) {
                            FreeSubtitles.OS_V3 -> FreeSubtitles.searchOsV3(client, imdb.await(), season, episode)
                            FreeSubtitles.SUBTITLECAT -> FreeSubtitles.searchCat(client, title, season, episode)
                            SubDL.NAME -> SubDL.search(client, title, imdbId, season, episode, keyedLang, tmdbId, year)
                            SubSource.NAME -> SubSource.search(client, title, imdbId, season, episode, keyedLang)
                            else -> OpenSubtitles.search(client, title, imdbId, season, episode, keyedLang).map {
                                SubtitleHit("OpenSubtitles", it.fileId.toString(), SubtitleLanguages.normalize(it.language), it.release,
                                    it.downloads, it.hearingImpaired)
                            }
                        }
                    } ?: throw IllegalStateException("took too long")
                }.map { hits -> if (everyLang) hits else hits.filter { sameLanguage(it.language, language) } }
            }
        }.awaitAll()
        // A keyless site that simply has nothing is not an error; failures and time-outs are.
        val errors = jobs.mapNotNull { (p, r) -> r.exceptionOrNull()?.let { p to (it.message ?: "search failed") } }.toMap()
        Outcome(merge(jobs.map { it.second.getOrDefault(emptyList()) }, if (everyLang) 400 else 150), errors, providers)
    }

    /**
     * R28 item 51: the subtitle list's filters. [languages] keeps those languages (a country's), [site] one site,
     * [hideHi] / [hideMachine] drop hearing-impaired and machine-translated files. People's subtitles come before
     * machine translations; the merge order stays otherwise.
     */
    fun filter(hits: List<SubtitleHit>, languages: Set<String>?, site: String?, hideHi: Boolean, hideMachine: Boolean): List<SubtitleHit> =
        hits.filter { h ->
            (languages == null || dev.asfakul.yumeiro.l10n.WorldLanguages.canonical(h.language) in languages || h.language in languages) &&
                (site == null || h.provider == site) && !(hideHi && h.hearingImpaired) && !(hideMachine && h.machine)
        }.sortedBy { it.machine }

    /** "pt" matches "pt" only; "pt-br" matches "pt-br"; everything else by its base code. */
    internal fun sameLanguage(a: String, b: String): Boolean {
        val x = dev.asfakul.yumeiro.l10n.WorldLanguages.canonical(a)
        val y = dev.asfakul.yumeiro.l10n.WorldLanguages.canonical(b)
        return x == y
    }

    /** Interleaves the sites' lists (best of each first) so no single site floods the top. */
    internal fun merge(lists: List<List<SubtitleHit>>, cap: Int = 90): List<SubtitleHit> {
        val out = mutableListOf<SubtitleHit>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) lists.forEach { l -> l.getOrNull(i)?.let(out::add) }
        return out.distinctBy { it.key }.take(cap)
    }

    /**
     * A URL the player can load for [hit]: OpenSubtitles hands out a temporary https link; SubDL and
     * SubSource send a ZIP, which is unpacked into the app cache (episode picked from season packs).
     */
    suspend fun resolve(context: Context, client: OkHttpClient, hit: SubtitleHit, season: Int?, episode: Int?): String = withContext(Dispatchers.IO) {
        if (hit.provider == "OpenSubtitles") return@withContext OpenSubtitles.link(client, hit.id.toLong())
        // Keyless sites hand out the file itself (https, UTF-8 for OpenSubtitles v3).
        hit.url?.takeIf { it.startsWith("https://") }?.let { return@withContext it }
        val file = fetchToFile(context, client, hit, season, episode)
        Uri.fromFile(file).toString()
    }

    /** Downloads and unpacks [hit] into cacheDir/subtitles; returns the subtitle file. */
    suspend fun fetchToFile(context: Context, client: OkHttpClient, hit: SubtitleHit, season: Int?, episode: Int?): File = withContext(Dispatchers.IO) {
        val bytes = when (hit.provider) {
            SubDL.NAME -> SubDL.download(client, hit)
            SubSource.NAME -> SubSource.download(client, hit)
            else -> throw IllegalArgumentException("Unknown subtitle site")
        }
        val entry = SubtitleArchive.pick(bytes, season, episode)
            ?: throw IllegalStateException("No text subtitle in this download (try another one)")
        val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        val safeId = hit.id.replace(RX_SUBTITLEHUB_1, "_").takeLast(60)
        val file = File(dir, "${hit.provider.lowercase()}_${safeId}_${episode ?: 0}.${entry.extension}")
        file.writeText(entry.text, Charsets.UTF_8)
        file
    }
}
