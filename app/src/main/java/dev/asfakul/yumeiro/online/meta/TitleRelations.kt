/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.meta

import android.content.Context
import dev.asfakul.yumeiro.intel.Discovery
import dev.asfakul.yumeiro.intel.MediaCategory
import dev.asfakul.yumeiro.intel.TasteSignals
import dev.asfakul.yumeiro.online.OnlineDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * r31 §9 (group G) "Relations": the other entries of the same story (sequel, prequel, side story, spin-off, the
 * manga or novel it adapts) of an anime, from AniList's public relations list (no account). Each one opens the
 * way a pick does (the app finds it in the installed sources). Titles AniList doesn't know show no Relations tab.
 */
object TitleRelations {
    /** One related entry; [kind] is AniList's relation type (SEQUEL, PREQUEL, ADAPTATION …). */
    data class Relation(val kind: String, val rec: Discovery.Rec, val format: String?)

    private const val NS = "title_relations"
    private const val CACHE_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX = 24

    private const val QUERY = "query(\$id:Int,\$mal:Int){Media(id:\$id,idMal:\$mal,type:ANIME){relations{edges{relationType(version:2) " +
        "node{id idMal type format isAdult title{romaji english} seasonYear startDate{year} coverImage{large}}}}}}"

    /** AniList GraphQL (query, variables) → `data`, or null. Tests replace it. */
    @Volatile internal var aniList: suspend (String, JSONObject) -> JSONObject? = { q, v ->
        withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.anime.AniList.graphqlOrThrow(dev.asfakul.yumeiro.network.NetworkClient.get(), q, v, null) }
    }

    /** Order on the row: the story's own line first (prequel, sequel), then the rest, then what isn't a story entry. */
    private val ORDER = listOf("PREQUEL", "SEQUEL", "PARENT", "SIDE_STORY", "SPIN_OFF", "ALTERNATIVE", "SUMMARY", "SOURCE", "ADAPTATION", "COMPILATION", "CONTAINS", "OTHER", "CHARACTER")

    /** Relations of [d] (anime only), or an empty list; never throws. Off the main thread. */
    suspend fun load(context: Context, d: OnlineDetail): List<Relation> = withContext(Dispatchers.IO) {
        if (MediaCategory.of(d) != MediaCategory.ANIME || dev.asfakul.yumeiro.online.AdultContent.isAdult(d.api, d.type)) return@withContext emptyList()
        runCatching {
            var al = d.aniListId
            val mal = d.malId
            if (al == null && mal == null) {
                val ref = dev.asfakul.yumeiro.intel.TasteRefs.online(d) ?: return@runCatching emptyList()
                al = dev.asfakul.yumeiro.intel.MetaCache.lookup(context.applicationContext, TasteSignals.Entry(ref.key, ref.category, ref.title, ref.cover, ref.year, ref.ids))?.ids?.anilist
                    ?: return@runCatching emptyList()
            }
            val key = al?.let { "al$it" } ?: "mal$mal"
            val text = dev.asfakul.yumeiro.cache.DataCache.read(NS, key, CACHE_MS) ?: run {
                val vars = JSONObject().apply { al?.let { put("id", it) } ?: put("mal", mal) }
                val data = aniList(QUERY, vars) ?: return@runCatching emptyList()
                data.toString().also { if (parse(data).isNotEmpty()) dev.asfakul.yumeiro.cache.DataCache.write(NS, key, it) }
            }
            parse(JSONObject(text))
        }.getOrDefault(emptyList())
    }

    /** AniList `data` → relations (pure): adult entries and music videos dropped, story order, at most 24. */
    fun parse(data: JSONObject): List<Relation> {
        val edges = data.optJSONObject("Media")?.optJSONObject("relations")?.optJSONArray("edges") ?: return emptyList()
        val out = ArrayList<Relation>()
        for (i in 0 until edges.length()) {
            val e = edges.optJSONObject(i) ?: continue
            val n = e.optJSONObject("node") ?: continue
            if (n.optBoolean("isAdult")) continue
            val format = n.optString("format").takeIf { it.isNotBlank() && it != "null" }
            if (format == "MUSIC") continue
            val id = n.optInt("id").takeIf { it > 0 } ?: continue
            val t = n.optJSONObject("title")
            val title = (t?.optString("english")?.takeIf { it.isNotBlank() && it != "null" } ?: t?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }) ?: continue
            val cat = when {
                n.optString("type") == "ANIME" -> MediaCategory.ANIME
                format == "NOVEL" -> MediaCategory.NOVEL
                else -> MediaCategory.MANGA
            }
            val year = n.optInt("seasonYear").takeIf { it > 0 } ?: n.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }
            val cover = n.optJSONObject("coverImage")?.optString("large")?.takeIf { it.startsWith("https://") }
            val mal = n.optInt("idMal").takeIf { it > 0 }
            val kind = e.optString("relationType").ifBlank { "OTHER" }
            out += Relation(kind, Discovery.Rec("al:$id", cat, title, cover, year, TasteSignals.Ids(anilist = id, mal = mal), format = format), format)
        }
        return out.distinctBy { it.rec.key }.sortedBy { ORDER.indexOf(it.kind).let { i -> if (i < 0) ORDER.size else i } }.take(MAX)
    }
}
