/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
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
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * R28 item 19: runtime adapter for Zangetsu provider repositories (https://github.com/Spyou/zangetsu-providers).
 * The repository's `index.json` lists sources; each is one plain `.js` file whose top-level functions
 * (`getHome`, `popular`, `search`, `getDetail`, `getEpisodes`, `getVideoSources`) return values or
 * promises. They map onto CloudStream's [MainAPI] like SkyStream's, so they show up as normal sources
 * in Home, search, details and the player. Same sandbox as the other script ecosystems (ADR-047):
 * a fresh QuickJS per call, memory and time caps, request budget and the SRC-2 network guard.
 * Written from the repository's public function contract; no Zangetsu code is used. Not supported
 * (reported, not faked): browser-rendered fetches, torrents, DRM and the app's own settings pages.
 */
object ZangetsuAdapter : RuntimeAdapter {
    internal val htmlTag = Regex("<[^>]*>")
    override val ecosystem = SourceHub.Ecosystem.ZANGETSU
    override val flag = FeatureFlags.Flag.SCRIPTS_ZANGETSU
    const val PRELUDE = "zangetsu_runtime.js"
    const val MAX_ROWS = 16
    const val MAX_ITEMS = 60
    const val MAX_EPISODES = 3000
    const val MAX_STREAMS = 100
    const val MAX_PAGES = 20

    override fun required(p: PluginEntry): Set<String> = setOf(ZangetsuManifestParser.FILE)

    override suspend fun prepare(context: Context, plugin: EcosystemRegistry.Installed, dir: File): JsonObject =
        JsonObject(emptyMap())

    override fun build(context: Context, plugin: EcosystemRegistry.Installed, dir: File, displayName: String): MainAPI {
        val file = File(dir, ZangetsuManifestParser.FILE)
        require(file.isFile && file.length() > 0) { "This source has no code" }
        val kinds = (plugin.extra["types"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        return ZangetsuProvider(context.applicationContext, plugin, file, displayName, typeOf(kinds.firstOrNull()), kinds.any { it.equals("nsfw", true) })
    }

    // region mapping (pure, unit-tested)

    internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    internal fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()

    fun typeOf(t: String?, fallback: TvType = TvType.Movie): TvType = when (t?.lowercase()) {
        "anime", "ona", "ova", "special" -> TvType.Anime
        "series", "tv", "show", "tvseries" -> TvType.TvSeries
        "movie", "film" -> TvType.Movie
        else -> fallback
    }

    data class Item(val title: String, val url: String, val poster: String?, val type: TvType)

    fun itemsOf(e: JsonElement?, fallback: TvType = TvType.Movie): List<Item> =
        (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val url = o.str("url") ?: o.str("id") ?: return@mapNotNull null
            Item(o.str("title") ?: o.str("name") ?: url, url, o.str("cover") ?: o.str("poster") ?: o.str("image"), typeOf(o.str("type"), fallback))
        }.distinctBy { it.url }.take(MAX_ITEMS)

    /** getHome's rows, `[{title, items}]`, empty rows dropped. */
    fun homeOf(e: JsonElement?, fallback: TvType = TvType.Movie): List<Pair<String, List<Item>>> =
        (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .map { r -> (r.str("title") ?: r.str("name") ?: "") to itemsOf(r["items"], fallback) }
            .filter { it.first.isNotBlank() && it.second.isNotEmpty() }.take(MAX_ROWS)

    data class Ep(val url: String, val number: Int, val name: String?, val season: Int, val poster: String?)

    fun episodesOf(e: JsonElement?): List<Ep> =
        (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapIndexedNotNull { i, o ->
            val url = o.str("url") ?: o.str("id") ?: return@mapIndexedNotNull null
            Ep(url, o.int("number") ?: o.int("episode") ?: (i + 1), o.str("title") ?: o.str("name"), o.int("season") ?: 1, o.str("image") ?: o.str("thumbnail"))
        }.distinctBy { it.url }.take(MAX_EPISODES)

    /**
     * Episodes listed once per audio (`sub:1`, `dub:1`, ...) become one episode each: the first url
     * plays, the others are asked too when links load, so Sub and Dub both show in the source list.
     */
    data class Merged(val ep: Ep, val urls: List<String>)

    fun mergeAudio(eps: List<Ep>): List<Merged> =
        eps.groupBy { it.season to it.number }.values.map { g -> Merged(g.first(), g.map { it.url }.distinct().take(4)) }
            .sortedWith(compareBy({ it.ep.season }, { it.ep.number }))

    /** loadLinks data: the urls of one episode. A single url stays as is (also what a movie passes). */
    fun dataOf(urls: List<String>): String = if (urls.size == 1) urls.single() else JsonArray(urls.map(::JsonPrimitive)).toString()

    fun urlsOf(data: String): List<String> = if (!data.startsWith("[")) listOf(data) else
        runCatching { (RepoFormats.json.parseToJsonElement(data) as JsonArray).mapNotNull { (it as? JsonPrimitive)?.contentOrNull } }.getOrNull()?.ifEmpty { null } ?: listOf(data)

    /** What one video source becomes. */
    sealed interface Stream {
        data class Ok(
            val url: String, val label: String, val quality: Int, val headers: Map<String, String>,
            val type: ExtractorLinkType, val subtitles: List<Pair<String, String>>,
        ) : Stream
        data class Skip(val reason: String) : Stream
    }

    fun streamOf(o: JsonObject, sourceName: String): Stream {
        val url = o.str("url") ?: return Stream.Skip("No link")
        if (url.startsWith("magnet:", true) || url.substringBefore('?').endsWith(".torrent", true)) return Stream.Skip("Torrent")
        if (o.str("drm") != null || o.str("licenseUrl") != null) return Stream.Skip("DRM")
        if (!url.startsWith("https://") && !url.startsWith("http://")) return Stream.Skip("Unsupported link")
        val headers = (o["headers"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()
        val q = o.str("quality")
        val container = o.str("container")?.lowercase()
        val path = url.substringBefore('?').lowercase()
        val type = when {
            container == "hls" || path.endsWith(".m3u8") -> ExtractorLinkType.M3U8
            container == "dash" || path.endsWith(".mpd") -> ExtractorLinkType.DASH
            else -> ExtractorLinkType.VIDEO
        }
        val audio = when (o.str("kind")?.lowercase()) { "dub" -> "Dub"; "sub" -> "Sub"; "raw" -> "Raw"; else -> null }
        val label = listOfNotNull(o.str("label") ?: o.str("server") ?: o.str("name"), audio, q?.let { if (it.all(Char::isDigit)) "${it}p" else it })
            .distinct().joinToString(" · ").ifBlank { sourceName }.take(160)
        val subs = (o["subtitles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .mapNotNull { s -> s.str("url")?.let { (s.str("label") ?: s.str("lang") ?: "Subtitle") to it } }
        return Stream.Ok(url, label, VegaAdapter.qualityOf(q, o.str("label")), headers, type, subs)
    }

    // endregion
}

internal class ZangetsuProvider(
    private val context: Context,
    private val plugin: EcosystemRegistry.Installed,
    private val file: File,
    displayName: String,
    private val kind: TvType,
    adult: Boolean = false,
) : MainAPI(), EcosystemLogo {
    override val logoUrl: String? get() = plugin.logoUrl()
    override var name = displayName
    override var lang = plugin.lang ?: "all"
    override var mainUrl = "https://${plugin.id}.zangetsu.invalid"
    override val hasMainPage = true
    // An 18+ source says so the way CloudStream ones do, so Yumeiro's 18+ rules (feeds, history) apply.
    override val supportedTypes = if (adult) setOf(TvType.NSFW) else setOf(TvType.Movie, TvType.TvSeries, TvType.Anime)
    override val mainPage: List<MainPageData> = listOf(MainPageData("Home", ""))

    init { sourcePlugin = "yumeiro-bridge:zangetsu:" + plugin.key }

    private suspend fun call(fn: String, vararg args: JsonElement): JsonElement {
        val js = withContext(Dispatchers.IO) { file.readText() }
        return ScriptRuntime.call(
            context, plugin.storeName, listOf(ScriptRuntime.Module("source", file, raw = true, code = js)), "source", fn,
            JsonArray(args.toList()).toString(), invoker = "__invokeZan",
            globals = mapOf("__SOURCE_ID" to JsonPrimitive(plugin.id).toString(), "__settings" to "{}"),
            preludes = listOf(ZangetsuAdapter.PRELUDE),
        )
    }

    private val opts get() = JsonObject(emptyMap())

    private fun results(items: List<ZangetsuAdapter.Item>): List<SearchResponse> = items.map { i ->
        newMovieSearchResponse(i.title, i.url, i.type, fix = false) { posterUrl = i.poster }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        if (page > 1) return newHomePageResponse(request.name, emptyList(), false)
        val rows = runCatching { ZangetsuAdapter.homeOf(call("getHome", opts), kind) }.getOrDefault(emptyList())
            .ifEmpty { listOf("Popular" to ZangetsuAdapter.itemsOf(call("popular", opts), kind)).filter { it.second.isNotEmpty() } }
        return newHomePageResponse(rows.map { (title, items) -> HomePageList(title, results(items)) }, false)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val items = ZangetsuAdapter.itemsOf(call("search", JsonPrimitive(query), JsonPrimitive(page), opts), kind)
        return newSearchResponseList(results(items), items.isNotEmpty() && page < ZangetsuAdapter.MAX_PAGES)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse { return with(ZangetsuAdapter) {
        val info = call("getDetail", JsonPrimitive(url), opts) as? JsonObject ?: error("This source returned no details")
        val title = info.str("title") ?: url
        val type = typeOf(info.str("type"), kind)
        val itemUrl = info.str("url") ?: url
        var eps = episodesOf(info["episodes"])
        if (eps.isEmpty()) eps = runCatching { episodesOf(call("getEpisodes", JsonPrimitive(itemUrl), opts)) }.getOrDefault(emptyList())
        val poster = info.str("cover") ?: info.str("poster")
        val plotText = info.str("description")?.let { it.replace(htmlTag, "").trim() }
        val tagList = (info["genres"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        if (type == TvType.Movie && eps.size <= 1) {
            return newMovieLoadResponse(title, itemUrl, TvType.Movie, eps.firstOrNull()?.url ?: itemUrl) {
                posterUrl = poster; plot = plotText; tags = tagList; year = info.int("year")
            }
        }
        val episodes = mergeAudio(eps).map { m ->
            val e = m.ep
            newEpisode(dataOf(m.urls), { name = e.name; season = e.season; episode = e.number; posterUrl = e.poster }, false)
        }
        newTvSeriesLoadResponse(title, itemUrl, if (type == TvType.Movie) TvType.TvSeries else type, episodes) {
            posterUrl = poster; plot = plotText; tags = tagList; year = info.int("year")
        }
    } }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val urls = ZangetsuAdapter.urlsOf(data)
        // One failing audio (say the dub server) must not hide the other.
        val answers = urls.map { u -> runCatching { (call("getVideoSources", JsonPrimitive(u)) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject } } }
        if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
        val streams = answers.flatMap { it.getOrDefault(emptyList()) }
        var found = false
        val skipped = HashMap<String, Int>()
        val seenSubs = HashSet<String>()
        for (o in streams.take(ZangetsuAdapter.MAX_STREAMS)) {
            when (val s = ZangetsuAdapter.streamOf(o, name)) {
                is ZangetsuAdapter.Stream.Skip -> skipped[s.reason] = (skipped[s.reason] ?: 0) + 1
                is ZangetsuAdapter.Stream.Ok -> {
                    callback(newExtractorLink(name, s.label, s.url, s.type) {
                        headers = s.headers
                        referer = s.headers["Referer"] ?: s.headers["referer"] ?: ""
                        quality = s.quality
                    })
                    s.subtitles.forEach { (label, u) -> if (seenSubs.add(u)) subtitleCallback(SubtitleFile(label, u)) }
                    found = true
                }
            }
        }
        if (skipped.isNotEmpty()) android.util.Log.i("ZangetsuProvider", "$name: skipped $skipped")
        return found
    }
}
