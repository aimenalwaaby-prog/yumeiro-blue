/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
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
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.lookup.StreamLookup
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.novel.NovelBackend
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

/**
 * R28 item 39: Sora (Sulfur) modules. A module is a JSON manifest and one script whose top-level async
 * functions answer with (usually stringified) JSON. Which kind a module is comes from its functions, as in
 * Sora: `extractChapters` + `extractImages` is a manga source (Manga reader), `extractChapters` +
 * `extractText` a novel source (Novels), anything else a video source (`searchResults`, `extractDetails`,
 * `extractEpisodes`, `extractStreamUrl`), shown in Home, search, Yumix and the player like every other source.
 * With `asyncJS: false` (old modules) Yumeiro fetches the page and passes its HTML, as Sora does.
 * Written from the public module contract (SoraDev README, MIT; soradocs.readthedocs.io); no Sora code is used.
 * Same sandbox as the other script ecosystems: fresh QuickJS per call, caps, request budget, SRC-2 network guard.
 * Sora modules have no catalog of their own (search only), so video ones browse Cinemeta's popular lists
 * through [dev.asfakul.yumeiro.sources.lookup.StreamLookup.catalogPage] the way Nuvio scrapers do.
 */
object SoraAdapter : ReaderAdapter {
    override val ecosystem = SourceHub.Ecosystem.SORA
    override val flag = FeatureFlags.Flag.SCRIPTS_SORA
    const val PRELUDE = "sora_runtime.js"
    const val KIND = "soraKind"
    const val MAX_ITEMS = 80
    const val MAX_EPISODES = 3000
    const val MAX_STREAMS = 60

    override fun required(p: PluginEntry): Set<String> = setOf(SoraModuleParser.FILE)

    enum class Kind { VIDEO, MANGA, NOVEL }

    private fun has(code: String, fn: String) = dev.asfakul.yumeiro.text.RegexCache.get("\\b$fn\\b").containsMatchIn(code)

    /** The module's kind from the functions it defines (manifest `type` only breaks a tie). */
    fun kindOf(code: String, declared: String? = null): Kind = when {
        has(code, "extractChapters") && has(code, "extractImages") -> Kind.MANGA
        has(code, "extractChapters") && has(code, "extractText") -> Kind.NOVEL
        has(code, "extractStreamUrl") || has(code, "extractEpisodes") -> Kind.VIDEO
        declared?.lowercase()?.let { it.contains("manga") || it.contains("comic") } == true -> Kind.MANGA
        declared?.lowercase()?.let { it.contains("novel") || it.contains("book") } == true -> Kind.NOVEL
        else -> Kind.VIDEO
    }

    /** Sora scripts are written as ES modules (`export async function …`); the sandbox runs them as a plain script. */
    fun scriptOf(code: String): String = code
        .replace(exportDefault, "$1")
        .replace(exportDecl, "$1$2")
    private val exportDefault = Regex("(^|\\n)\\s*export\\s+default\\s+")
    private val exportDecl = Regex("(^|[\\n;])(\\s*)export\\s+(?=(async\\s+)?function|const|let|var|class)")

    override suspend fun prepare(context: Context, plugin: EcosystemRegistry.Installed, dir: File): JsonObject {
        val code = withContext(Dispatchers.IO) { File(dir, SoraModuleParser.FILE).readText() }
        val declared = meta(plugin)?.let { (it["type"] as? JsonPrimitive)?.contentOrNull ?: (it["category"] as? JsonPrimitive)?.contentOrNull }
        return JsonObject(mapOf(KIND to JsonPrimitive(kindOf(code, declared).name)))
    }

    fun meta(p: EcosystemRegistry.Installed): JsonObject? = p.extra["meta"] as? JsonObject

    fun kind(p: EcosystemRegistry.Installed): Kind = (p.extra[KIND] as? JsonPrimitive)?.contentOrNull?.let { k -> Kind.entries.firstOrNull { it.name == k } } ?: Kind.VIDEO

    override fun build(context: Context, plugin: EcosystemRegistry.Installed, dir: File, displayName: String): MainAPI? {
        if (kind(plugin) != Kind.VIDEO) return null
        val file = File(dir, SoraModuleParser.FILE)
        require(file.isFile && file.length() > 0) { "This module has no code" }
        return SoraVideoProvider(context.applicationContext, plugin, file, displayName, EcosystemRegistry.isAdult(plugin))
    }

    override fun publishReaders(context: Context, installed: List<EcosystemRegistry.Installed>, dirOf: (EcosystemRegistry.Installed) -> File) {
        val app = context.applicationContext
        val manga = installed.filter { kind(it) == Kind.MANGA }.map { SoraManga(app, it, File(dirOf(it), SoraModuleParser.FILE)) }
        SourceHub.publishManga(EcosystemRegistry.bridgeKey(ecosystem), manga)
        val novels = installed.filter { kind(it) == Kind.NOVEL }.map { p ->
            NovelPlugin("sora:" + p.key, p.name, meta(p)?.str("baseUrl").orEmpty(), p.lang.orEmpty(), p.version, p.repoUrl, p.logoUrl().orEmpty(),
                format = NovelBackends.SORA) to SoraNovel(app, p, File(dirOf(p), SoraModuleParser.FILE))
        }
        NovelSources.publishExternal(EcosystemRegistry.bridgeKey(ecosystem), novels)
    }

    // region mapping (pure, unit-tested)

    internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    data class Item(val title: String, val href: String, val image: String?)

    /** `[{title, image|imageURL, href|id}]`. */
    fun itemsOf(e: JsonElement?): List<Item> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
        val href = o.str("href") ?: o.str("id") ?: o.str("url") ?: return@mapNotNull null
        Item(o.str("title") ?: o.str("name") ?: href, href, o.str("image") ?: o.str("imageURL") ?: o.str("imageUrl") ?: o.str("poster"))
    }.distinctBy { it.href }.take(MAX_ITEMS)

    data class Details(val description: String?, val aliases: String?, val airdate: String?, val tags: List<String>)

    /** `{description, aliases, airdate, tags}` or a list holding one. */
    fun detailsOf(e: JsonElement?): Details {
        val o = (e as? JsonObject) ?: ((e as? JsonArray)?.firstOrNull() as? JsonObject) ?: JsonObject(emptyMap())
        val tags = (o["tags"] as? JsonArray ?: o["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
        return Details(o.str("description")?.replace(ZangetsuAdapter.htmlTag, "")?.trim(), o.str("aliases"), o.str("airdate"), tags)
    }

    data class Ep(val href: String, val number: Int)

    fun episodesOf(e: JsonElement?): List<Ep> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapIndexedNotNull { i, o ->
        val href = o.str("href") ?: o.str("url") ?: return@mapIndexedNotNull null
        Ep(href, (o["number"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: (i + 1))
    }.distinctBy { it.href }.sortedBy { it.number }.take(MAX_EPISODES)

    data class Stream(val title: String, val url: String, val headers: Map<String, String>)

    /** A url string; `{streamUrl, subtitle}`; `{streams: [{title, streamUrl, headers}] or ["title", "url", …], subtitle(s)}`. */
    fun streamsOf(e: JsonElement?): Pair<List<Stream>, List<String>> {
        fun web(u: String?) = u?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        fun headers(o: JsonObject) = (o["headers"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()
        return when (e) {
            is JsonPrimitive -> listOfNotNull(web(e.contentOrNull)?.let { Stream("", it, emptyMap()) }) to emptyList()
            is JsonObject -> {
                val subs = when (val s = e["subtitles"] ?: e["subtitle"]) {
                    is JsonPrimitive -> listOfNotNull(web(s.contentOrNull))
                    is JsonArray -> s.mapNotNull { x -> web((x as? JsonPrimitive)?.contentOrNull ?: (x as? JsonObject)?.str("url")) }
                    else -> emptyList()
                }
                val streams = when (val s = e["streams"]) {
                    is JsonArray -> if (s.all { it is JsonPrimitive }) s.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.chunked(2).mapNotNull { p ->
                        if (p.size == 2) web(p[1])?.let { Stream(p[0], it, emptyMap()) } else web(p[0])?.let { Stream("", it, emptyMap()) }
                    } else s.mapNotNull { it as? JsonObject }.mapNotNull { o -> web(o.str("streamUrl") ?: o.str("url"))?.let { Stream(o.str("title").orEmpty(), it, headers(o)) } }
                    else -> listOfNotNull(web(e.str("streamUrl") ?: e.str("stream") ?: e.str("url"))?.let { Stream("", it, headers(e)) })
                }
                streams to subs
            }
            is JsonArray -> e.mapNotNull { x -> web((x as? JsonPrimitive)?.contentOrNull)?.let { Stream("", it, emptyMap()) } } to emptyList()
            else -> emptyList<Stream>() to emptyList()
        }.let { (s, subs) -> s.distinctBy { it.url }.take(MAX_STREAMS) to subs.distinct() }
    }

    data class Chapter(val id: String, val title: String, val number: Float, val group: String?, val lang: String)

    /** Manga: `{ "en": [ ["1", [{id, title, chapter, scanlation_group}]], … ] }`; a flat list is read too. */
    fun mangaChaptersOf(e: JsonElement?, preferred: String?): List<Chapter> {
        fun one(o: JsonObject, lang: String, label: String?) = (o.str("id") ?: o.str("href"))?.let { id ->
            val n = (o["chapter"] as? JsonPrimitive)?.contentOrNull?.toFloatOrNull() ?: label?.toFloatOrNull() ?: -1f
            Chapter(id, o.str("title") ?: label?.let { "Chapter $it" } ?: id, n, o.str("scanlation_group"), lang)
        }
        val all = when (e) {
            is JsonObject -> e.flatMap { (lang, groups) ->
                (groups as? JsonArray).orEmpty().flatMap { g ->
                    val pair = g as? JsonArray ?: return@flatMap emptyList()
                    val label = (pair.getOrNull(0) as? JsonPrimitive)?.contentOrNull
                    (pair.getOrNull(1) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { o -> one(o, lang, label) } }
                }
            }
            is JsonArray -> e.mapNotNull { (it as? JsonObject)?.let { o -> one(o, "", (o["number"] as? JsonPrimitive)?.contentOrNull) } }
            else -> emptyList()
        }
        val langs = all.map { it.lang }.distinct()
        val lang = preferred?.lowercase()?.let { p -> langs.firstOrNull { it.lowercase() == p } } ?: langs.firstOrNull { it.lowercase() == "en" } ?: langs.firstOrNull()
        // One entry per chapter (the first group listed), newest first as the reader expects.
        return all.filter { it.lang == lang }.distinctBy { it.id }.distinctBy { if (it.number >= 0) it.number.toString() else it.id }
            .sortedByDescending { it.number }
    }

    /** Novel: `[{title, href, number}]` in reading order. */
    fun novelChaptersOf(e: JsonElement?): List<NovelChapter> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
        val href = o.str("href") ?: o.str("url") ?: o.str("id") ?: return@mapNotNull null
        NovelChapter(o.str("title") ?: href, href, (o["number"] as? JsonPrimitive)?.doubleOrNull, null)
    }.distinctBy { it.path }

    fun imagesOf(e: JsonElement?): List<String> = (e as? JsonArray).orEmpty().mapNotNull { x ->
        ((x as? JsonPrimitive)?.contentOrNull ?: (x as? JsonObject)?.str("url"))?.takeIf { it.startsWith("http") }
    }

    /** Titles and posters seen in search answers (details answers carry neither), by href. */
    val seen = android.util.LruCache<String, Item>(600)

    const val FIND = "sora-find:"

    /** The search answer that is [title]: same name (letters and digits only), else the first. */
    fun bestMatch(items: List<Item>, title: String): Item? {
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val t = norm(title)
        return items.firstOrNull { norm(it.title) == t } ?: items.firstOrNull { norm(it.title).startsWith(t) || t.startsWith(norm(it.title)) } ?: items.firstOrNull()
    }

    fun searchUrl(meta: JsonObject?, keyword: String): String? = meta?.str("searchBaseUrl")?.replace("%s", URLEncoder.encode(keyword, "UTF-8"))

    // endregion
}

/** One call into a module (shared by the video, manga and novel sides). */
internal class SoraModule(private val context: Context, val plugin: EcosystemRegistry.Installed, private val file: File) {
    val meta: JsonObject? = SoraAdapter.meta(plugin)
    private val asyncJs: Boolean = (meta?.get("asyncJS") as? JsonPrimitive)?.booleanOrNull ?: true
    private val streamAsync: Boolean = (meta?.get("streamAsyncJS") as? JsonPrimitive)?.booleanOrNull ?: false

    suspend fun call(fn: String, vararg args: JsonElement): JsonElement {
        val js = withContext(Dispatchers.IO) { SoraAdapter.scriptOf(file.readText()) }
        return ScriptRuntime.call(
            context, plugin.storeName, listOf(ScriptRuntime.Module("module", file, raw = true, code = js)), "module", fn,
            JsonArray(args.toList()).toString(), invoker = "__invokeSora",
            globals = mapOf("__SOURCE_ID" to JsonPrimitive(plugin.id).toString()), preludes = listOf(SoraAdapter.PRELUDE),
        )
    }

    /** Old modules (`asyncJS: false`) get the page's HTML instead of its address. */
    suspend fun page(fn: String, url: String, stream: Boolean = false): JsonElement =
        if (asyncJs || (stream && streamAsync)) call(fn, JsonPrimitive(url)) else call(fn, JsonPrimitive(html(url)))

    suspend fun search(keyword: String, page: Int? = null): JsonElement =
        if (asyncJs) (if (page == null) call("searchResults", JsonPrimitive(keyword)) else call("searchResults", JsonPrimitive(keyword), JsonPrimitive(page)))
        else call("searchResults", JsonPrimitive(html(SoraAdapter.searchUrl(meta, keyword) ?: error("This module has no search address"))))

    private suspend fun html(url: String): String = withContext(Dispatchers.IO) {
        require(url.startsWith("https://") || url.startsWith("http://")) { "Only web links can be opened" }
        NetworkClient.get(context).newBuilder().addNetworkInterceptor(dev.asfakul.yumeiro.network.PublicOnly).build()
            .newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) error("${plugin.name} answered HTTP ${r.code}")
                r.body.string()
            }
    }
}

internal class SoraVideoProvider(
    context: Context,
    private val plugin: EcosystemRegistry.Installed,
    file: File,
    displayName: String,
    adult: Boolean,
) : MainAPI(), EcosystemLogo {
    private val module = SoraModule(context, plugin, file)
    override val logoUrl: String? get() = plugin.logoUrl()
    override var name = displayName
    override var lang = plugin.lang ?: "all"
    override var mainUrl = module.meta?.let { with(SoraAdapter) { it.str("baseUrl") } } ?: "https://${plugin.id}.sora.invalid"
    // R28 item 39: a module is search only (as in Sora). So that it can be picked in Yumix › Show videos from and
    // browsed, its pages are the same popular lists Nuvio scrapers browse; opening one finds it in the module.
    override val hasMainPage = true
    override val mainPage = listOf(
        com.lagradost.cloudstream3.MainPageData(tr(R.string.popular_series, "Popular series"), "series"),
        com.lagradost.cloudstream3.MainPageData(tr(R.string.popular_movies, "Popular movies"), "movie"),
    )
    override val supportedTypes = if (adult) setOf(TvType.NSFW) else setOf(TvType.Anime, TvType.Movie, TvType.TvSeries)

    init { sourcePlugin = "yumeiro-bridge:sora:" + plugin.key }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val hits = StreamLookup.catalogPage(request.data, page)
        val items = hits.map { h -> newMovieSearchResponse(h.name, SoraAdapter.FIND + h.name, if (h.kind == "series") TvType.TvSeries else TvType.Movie, fix = false) { posterUrl = h.poster; year = h.year } }
        return newHomePageResponse(request.name, items, items.isNotEmpty() && page < 10)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (page > 1) return newSearchResponseList(emptyList(), false)
        val items = SoraAdapter.itemsOf(module.search(query))
        items.forEach { SoraAdapter.seen.put(it.href, it) }
        return newSearchResponseList(items.map { i -> newMovieSearchResponse(i.title, i.href, TvType.Anime, fix = false) { posterUrl = i.image } }, false)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        if (url.startsWith(SoraAdapter.FIND)) {
            val title = url.removePrefix(SoraAdapter.FIND)
            val hit = SoraAdapter.bestMatch(SoraAdapter.itemsOf(module.search(title)).onEach { SoraAdapter.seen.put(it.href, it) }, title)
                ?: error("$title isn't on $name")
            return load(hit.href)
        }
        val d = runCatching { SoraAdapter.detailsOf(module.page("extractDetails", url)) }.getOrDefault(SoraAdapter.Details(null, null, null, emptyList()))
        val eps = SoraAdapter.episodesOf(module.page("extractEpisodes", url))
        val known = SoraAdapter.seen.get(url)
        val title = known?.title ?: d.aliases?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: url.substringAfterLast('/').ifBlank { url }
        val plotText = listOfNotNull(d.description, d.airdate?.let { "($it)" }).joinToString(" ").ifBlank { null }
        if (eps.size <= 1) return newMovieLoadResponse(title, url, TvType.Movie, eps.firstOrNull()?.href ?: url) { plot = plotText; tags = d.tags; posterUrl = known?.image }
        val episodes = eps.map { e -> newEpisode(e.href, { episode = e.number }, false) }
        return newTvSeriesLoadResponse(title, url, TvType.Anime, episodes) { plot = plotText; tags = d.tags; posterUrl = known?.image }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val (streams, subs) = SoraAdapter.streamsOf(module.page("extractStreamUrl", data, stream = true))
        streams.forEachIndexed { i, s ->
            val path = s.url.substringBefore('?').lowercase()
            val type = when { path.endsWith(".m3u8") || "m3u8" in path -> ExtractorLinkType.M3U8; path.endsWith(".mpd") -> ExtractorLinkType.DASH; else -> ExtractorLinkType.VIDEO }
            callback(newExtractorLink(name, s.title.ifBlank { if (streams.size > 1) "$name ${i + 1}" else name }, s.url, type) {
                headers = s.headers
                referer = s.headers["Referer"] ?: s.headers["referer"] ?: ""
                quality = VegaAdapter.qualityOf(null, s.title)
            })
        }
        subs.forEachIndexed { i, u -> subtitleCallback(SubtitleFile(if (subs.size > 1) "Subtitle ${i + 1}" else "Subtitle", u)) }
        return streams.isNotEmpty()
    }
}

internal class SoraManga(private val context: Context, private val plugin: EcosystemRegistry.Installed, file: File) : MangaProvider {
    private val module = SoraModule(context, plugin, file)
    override val id = "sora:" + plugin.key
    override val name = plugin.name
    override val lang = plugin.lang ?: "all"
    override val ecosystem = SourceHub.Ecosystem.SORA.label
    override val nsfw = EcosystemRegistry.isAdult(plugin)
    override val supportsLatest = false
    override val baseUrl: String? = module.meta?.let { with(SoraAdapter) { it.str("baseUrl") } }

    override fun coverHeaders(): Map<String, String> = baseUrl?.takeIf { it.startsWith("http") }?.let { mapOf("Referer" to it.trimEnd('/') + "/") }.orEmpty()

    private fun page(items: List<SoraAdapter.Item>) = MangaListPage(items.map { MangaItem(id, it.href, it.title, it.image) }, false)

    // Sora manga modules are search only; Popular asks for an empty search, which most of them answer with their front list.
    override suspend fun popular(page: Int) = if (page > 1) MangaListPage(emptyList(), false) else page(SoraAdapter.itemsOf(module.search("", 0)))
    override suspend fun latest(page: Int) = popular(page)
    override suspend fun search(query: String, page: Int) = page(SoraAdapter.itemsOf(module.search(query, page - 1)).onEach { SoraAdapter.seen.put(it.href, it) })

    override suspend fun details(url: String): MangaDetails {
        val d = SoraAdapter.detailsOf(module.page("extractDetails", url))
        val known = SoraAdapter.seen.get(url)
        return MangaDetails(id, url, known?.title ?: d.aliases?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: url.substringAfterLast('/'), known?.image, null, d.description, d.tags, null)
    }

    override suspend fun chapters(url: String): List<MangaChapter> = SoraAdapter.mangaChaptersOf(module.page("extractChapters", url), plugin.lang)
        .map { c -> MangaChapter(c.id, c.title, c.number, 0, c.group) }

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> =
        SoraAdapter.imagesOf(module.page("extractImages", chapterUrl)).mapIndexed { i, u -> MangaPageRef(i, chapterUrl, u) }

    override suspend fun image(page: MangaPageRef): MangaImage = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: error("No image")
        val b = Request.Builder().url(url)
        coverHeaders().forEach { (k, v) -> b.header(k, v) }
        NetworkClient.get(context).newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) error("Image failed (HTTP ${r.code})")
            MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }
}

internal class SoraNovel(context: Context, private val plugin: EcosystemRegistry.Installed, file: File) : NovelBackend {
    private val module = SoraModule(context, plugin, file)
    private val pid = "sora:" + plugin.key
    override val hasPopular: Boolean get() = false

    override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> {
        if (page > 1) return emptyList()
        // Search only, like Sora: an empty search is the module's front list when it has one.
        return SoraAdapter.itemsOf(runCatching { module.search("") }.getOrNull()).map { NovelItem(pid, it.title, it.href, it.image) }
            .ifEmpty { error("${plugin.name} has no list of its own; search it instead") }
    }

    override suspend fun search(query: String, page: Int): List<NovelItem> =
        if (page > 1) emptyList() else SoraAdapter.itemsOf(module.search(query)).onEach { SoraAdapter.seen.put(it.href, it) }.map { NovelItem(pid, it.title, it.href, it.image) }

    override suspend fun details(path: String): NovelDetails {
        val d = runCatching { SoraAdapter.detailsOf(module.page("extractDetails", path)) }.getOrDefault(SoraAdapter.Details(null, null, null, emptyList()))
        val chapters = SoraAdapter.novelChaptersOf(module.page("extractChapters", path))
        val known = SoraAdapter.seen.get(path)
        val title = known?.title ?: d.aliases?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: path.substringAfterLast('/').ifBlank { path }
        return NovelDetails(pid, path, title, known?.image, null, null, d.description, d.tags, dev.asfakul.yumeiro.sources.novel.NovelParse.readingOrder(chapters))
    }

    override suspend fun chapterHtml(path: String): String =
        (module.page("extractText", path) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: error("${plugin.name} returned no text for this chapter")

    override fun webUrl(path: String): String? = path.takeIf { it.startsWith("http") }
}
