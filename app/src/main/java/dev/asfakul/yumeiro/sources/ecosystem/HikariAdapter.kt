/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import com.hikari.ext.HikariCatalog
import com.hikari.ext.HikariEpisode
import com.hikari.ext.HikariMedia
import com.hikari.ext.HikariMediaType
import com.hikari.ext.HikariProvider
import com.hikari.ext.HikariStream
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import dalvik.system.PathClassLoader
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.online.ExtensionScanner
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.util.zip.ZipFile

/**
 * R28 item 19: runtime adapter for Hikari extensions (https://github.com/codegeasse1/hikari-extensions).
 * A `.hiki` is a zip with `classes.dex` and `manifest.json {mainClass}`; the class implements
 * [HikariProvider] (Yumeiro ships that interface, see com/hikari/ext/HikariSdk.kt). It is checked by
 * the same scanner as CloudStream extensions before it is loaded, saved read-only, opened with a
 * [PathClassLoader] like CloudStream plugins, and mapped onto [MainAPI] so it shows up as a normal
 * source: catalogs become Home rows, then search, details, episodes and streams. Not supported
 * (reported, not faked): torrents, YouTube ids and external-player links; the bundle files that
 * pack CloudStream plugins (Yumeiro runs those from their own CloudStream repositories).
 */
object HikariAdapter : RuntimeAdapter {
    override val ecosystem = SourceHub.Ecosystem.HIKARI
    override val flag = FeatureFlags.Flag.SCRIPTS_HIKARI
    const val MAX_ITEMS = 80
    const val MAX_EPISODES = 3000
    const val MAX_STREAMS = 100
    const val MAX_ROWS = 16

    override fun required(p: PluginEntry): Set<String> = setOf(HikariRepoParser.FILE)

    /** mainClass from manifest.json; refuses bundles and files the extension scanner calls dangerous. */
    fun inspect(file: File): String {
        val report = ExtensionScanner.scan(file.readBytes())
        require(report.level != ExtensionScanner.Level.DANGER) {
            "Blocked by the extension check: " + report.findings.filter { it.level == ExtensionScanner.Level.DANGER }.joinToString { it.title }.ifBlank { "dangerous code" }
        }
        ZipFile(file).use { z ->
            require(z.entries().asSequence().none { it.name.endsWith(".cs3", true) }) { "This file bundles CloudStream plugins: add their CloudStream repository instead" }
            val m = z.getEntry("manifest.json") ?: error("This extension has no manifest.json")
            require(m.size in 1..64 * 1024) { "manifest.json is too big" }
            val o = RepoFormats.json.parseToJsonElement(z.getInputStream(m).use { it.readBytes().decodeToString() }) as? JsonObject ?: error("manifest.json is not valid")
            return (o["mainClass"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: error("manifest.json has no mainClass")
        }
    }

    override suspend fun prepare(context: Context, plugin: EcosystemRegistry.Installed, dir: File): JsonObject {
        val main = inspect(File(dir, HikariRepoParser.FILE))
        return buildJsonObject { put("mainClass", main) }
    }

    override fun build(context: Context, plugin: EcosystemRegistry.Installed, dir: File, displayName: String): MainAPI {
        HikariHost.app = context.applicationContext
        val file = File(dir, HikariRepoParser.FILE)
        val main = (plugin.extra["mainClass"] as? JsonPrimitive)?.contentOrNull ?: inspect(file)
        // Android 14+ refuses to load writable code files.
        runCatching { file.setReadOnly() }
        val loader = PathClassLoader(file.absolutePath, context.classLoader)
        val cls = loader.loadClass(main)
        val instance = runCatching { cls.getField("INSTANCE").get(null) }.getOrNull() ?: cls.getDeclaredConstructor().newInstance()
        val p = instance as? HikariProvider ?: error("$main is not a Hikari provider")
        return HikariProviderApi(p, plugin, displayName, EcosystemRegistry.isAdult(plugin))
    }

    // region mapping (pure, unit-tested)

    fun tvTypeOf(m: HikariMediaType, raw: String = ""): TvType = when {
        raw.contains("anime", true) -> TvType.Anime
        m == HikariMediaType.SERIES -> TvType.TvSeries
        else -> TvType.Movie
    }

    /** A title as a url: everything getMeta / getEpisodes / getStreams need to rebuild it. */
    fun encode(m: HikariMedia): String = buildJsonObject {
        put("i", m.id); put("t", m.title); put("y", m.type.name)
        m.posterUrl?.let { put("p", it) }; m.year?.let { put("yr", it) }
        if (m.rawType.isNotEmpty()) put("r", m.rawType)
    }.toString()

    fun decode(s: String): HikariMedia {
        val o = runCatching { RepoFormats.json.parseToJsonElement(s) as? JsonObject }.getOrNull() ?: return HikariMedia(s, s, HikariMediaType.UNKNOWN)
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        return HikariMedia(
            id = str("i") ?: s, title = str("t") ?: s,
            type = runCatching { HikariMediaType.valueOf(str("y") ?: "") }.getOrDefault(HikariMediaType.UNKNOWN),
            posterUrl = str("p"), year = str("yr")?.toIntOrNull(), rawType = str("r") ?: "",
        )
    }

    fun encodeEpisode(m: HikariMedia, e: HikariEpisode?): String = buildJsonObject {
        put("m", encode(m))
        if (e != null) { put("n", e.number); put("e", e.id); put("s", e.season); e.name?.let { put("nm", it) } }
    }.toString()

    fun decodeEpisode(s: String): Pair<HikariMedia, HikariEpisode?> {
        val o = RepoFormats.json.parseToJsonElement(s) as JsonObject
        fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        val m = decode(str("m") ?: "")
        val id = str("e") ?: return m to null
        return m to HikariEpisode(number = str("n")?.toIntOrNull() ?: 1, id = id, name = str("nm"), season = str("s")?.toIntOrNull() ?: 1)
    }

    sealed interface Stream {
        data class Ok(val url: String, val label: String, val quality: Int, val headers: Map<String, String>, val type: ExtractorLinkType, val subtitles: List<Pair<String, String>>) : Stream
        data class Skip(val reason: String) : Stream
    }

    fun streamOf(s: HikariStream, sourceName: String): Stream {
        if (s.isTorrent || s.infoHash != null || s.url.startsWith("magnet:", true)) return Stream.Skip("Torrent")
        if (s.ytId != null) return Stream.Skip("YouTube")
        if (s.externalUrl) return Stream.Skip("External player")
        if (!s.url.startsWith("https://") && !s.url.startsWith("http://")) return Stream.Skip("Unsupported link")
        val path = s.url.substringBefore('?').lowercase()
        val type = when {
            s.isM3u8 || path.endsWith(".m3u8") -> ExtractorLinkType.M3U8
            s.isMpd || path.endsWith(".mpd") -> ExtractorLinkType.DASH
            else -> ExtractorLinkType.VIDEO
        }
        return Stream.Ok(s.url, s.name.ifBlank { sourceName }.take(160), VegaAdapter.qualityOf(s.name), s.headers, type, s.subtitles.map { it.lang to it.url })
    }

    // endregion
}

internal class HikariProviderApi(
    private val p: HikariProvider,
    plugin: EcosystemRegistry.Installed,
    displayName: String,
    adult: Boolean,
) : MainAPI() {
    override var name = displayName
    override var lang = plugin.lang ?: "all"
    override var mainUrl = runCatching { p.mainUrl }.getOrNull()?.takeIf { it.startsWith("http") } ?: "https://${plugin.id}.hikari.invalid"
    override val hasMainPage = true
    override val supportedTypes: Set<TvType> = if (adult) setOf(TvType.NSFW) else
        runCatching { p.tvTypes }.getOrDefault(emptySet()).map { HikariAdapter.tvTypeOf(it) }.toSet().ifEmpty { setOf(TvType.Movie, TvType.TvSeries) } + TvType.Anime
    private val catalogs: List<HikariCatalog> = runCatching { p.catalogs() }.getOrDefault(emptyList()).take(HikariAdapter.MAX_ROWS)
    override val mainPage: List<MainPageData> = catalogs.map { MainPageData(it.name, it.id) }.ifEmpty { listOf(MainPageData("Home", "")) }

    init { sourcePlugin = "yumeiro-bridge:hikari:" + plugin.key }

    private fun results(items: List<HikariMedia>): List<SearchResponse> = items.take(HikariAdapter.MAX_ITEMS).distinctBy { it.id }.map { m ->
        newMovieSearchResponse(m.title, HikariAdapter.encode(m), HikariAdapter.tvTypeOf(m.type, m.rawType), fix = false) { posterUrl = m.posterUrl; year = m.year }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val c = catalogs.firstOrNull { it.id == request.data } ?: return newHomePageResponse(request.name, emptyList(), false)
        val items = p.getCatalog(c, page)
        return newHomePageResponse(HomePageList(c.name, results(items)), items.isNotEmpty())
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val items = p.search(query, page)
        return newSearchResponseList(results(items), items.isNotEmpty() && page < 20)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        val base = HikariAdapter.decode(url)
        val m = runCatching { p.getMeta(base) }.getOrDefault(base)
        val eps = p.getEpisodes(m).orEmpty().take(HikariAdapter.MAX_EPISODES)
        val type = HikariAdapter.tvTypeOf(m.type, m.rawType)
        val itemUrl = HikariAdapter.encode(m)
        if (eps.isEmpty() || (m.type == HikariMediaType.MOVIE && eps.size == 1)) {
            return newMovieLoadResponse(m.title, itemUrl, TvType.Movie, HikariAdapter.encodeEpisode(m, eps.firstOrNull())) {
                posterUrl = m.posterUrl; backgroundPosterUrl = m.backdropUrl; plot = m.overview; tags = m.genres; year = m.year
            }
        }
        val episodes = eps.map { e ->
            newEpisode(HikariAdapter.encodeEpisode(m, e), { name = e.name; season = e.season; episode = e.number; posterUrl = e.image }, false)
        }
        return newTvSeriesLoadResponse(m.title, itemUrl, if (type == TvType.Movie) TvType.TvSeries else type, episodes) {
            posterUrl = m.posterUrl; backgroundPosterUrl = m.backdropUrl; plot = m.overview; tags = m.genres; year = m.year
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val (m, e) = HikariAdapter.decodeEpisode(data)
        var found = false
        val skipped = HashMap<String, Int>()
        val seenSubs = HashSet<String>()
        for (s in p.getStreams(m, e).take(HikariAdapter.MAX_STREAMS)) {
            when (val r = HikariAdapter.streamOf(s, name)) {
                is HikariAdapter.Stream.Skip -> skipped[r.reason] = (skipped[r.reason] ?: 0) + 1
                is HikariAdapter.Stream.Ok -> {
                    callback(newExtractorLink(name, r.label, r.url, r.type) {
                        headers = r.headers
                        referer = r.headers["Referer"] ?: r.headers["referer"] ?: ""
                        quality = r.quality
                    })
                    r.subtitles.forEach { (lang, u) -> if (seenSubs.add(u)) subtitleCallback(SubtitleFile(lang, u)) }
                    found = true
                }
            }
        }
        if (skipped.isNotEmpty()) android.util.Log.i("HikariProvider", "$name: skipped $skipped")
        return found
    }
}
