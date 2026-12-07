/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.anime

import dev.asfakul.yumeiro.tracking.v2.TrackMatch
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

// Precompiled once.
private val RX_SEASON = Regex("""(?i)\b(?:season\s*(\d{1,2})|(\d{1,2})(?:st|nd|rd|th)\s+season|s(\d{1,2})(?!\d)|part\s*(\d{1,2})|cour\s*(\d{1,2}))\b""")
private val RX_SEASON_WORD = Regex("""(?i)\b(second|third|fourth|fifth)\s+season\b""")
private val RX_SUBTITLE = Regex("""\s*[:\-–—]\s+.*$""")

/**
 * r41 item 54: which AniList / MyAnimeList entry and which episode number AniSkip's times are for.
 *
 * Before, [AnimeIds] took AniList's first search hit (often another season, the movie or a recap special), and a
 * source that numbers a show straight through (season 2 = episodes 13–24) asked season 1's id for episode 13, so the
 * intro / outro marks belonged to another video or there were none and auto-skip never fired.
 *
 * Now: every search hit is scored on its titles (romaji, English, native, synonyms; also without the season part),
 * the season asked for (the episode's season, else one in the title), year and format; and the episode number is
 * moved along the PREQUEL / SEQUEL chain until it falls inside one entry. Studied (not copied) from how AnymeX (MIT)
 * asks AniSkip with the exact entry's MAL id.
 */
object SkipMatch {
    data class Node(val aniListId: Int, val malId: Int?, val episodes: Int?, val format: String?, val prequel: Int?, val sequel: Int?)
    data class Target(val malId: Int, val episode: Int)

    private const val MIN_SCORE = 0.7
    private const val MAX_HOPS = 8
    private val EPISODIC = setOf("TV", "TV_SHORT", "ONA")

    /** The season number written in a title ("Season 2", "2nd Season", "S2", "Part 2", "Second Season"), or null. Pure. */
    fun seasonIn(title: String): Int? {
        RX_SEASON.find(title)?.let { m -> return m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull()?.takeIf { it in 1..40 } }
        RX_SEASON_WORD.find(title)?.let { m -> return when (m.groupValues[1].lowercase()) { "second" -> 2; "third" -> 3; "fourth" -> 4; else -> 5 } }
        return null
    }

    /** The title without its season part and anything after it, and without a ": subtitle". Pure. */
    fun base(title: String): String {
        val t = TrackMatch.clean(title)
        val cut = listOfNotNull(RX_SEASON.find(t)?.range?.first, RX_SEASON_WORD.find(t)?.range?.first).minOrNull()
        val head = (if (cut != null && cut > 0) t.substring(0, cut) else t).replace(RX_SUBTITLE, "").trim()
        return head.ifBlank { t }
    }

    /**
     * The best search hit for [title] (season [season], 1 when not known), or null when none is close enough. Pure.
     * [movie]: the source says this is a film (then films are preferred, otherwise series).
     */
    fun pick(title: String, season: Int?, year: Int?, movie: Boolean, candidates: List<TrackMatch.Candidate>): TrackMatch.Candidate? {
        val wantSeason = season ?: seasonIn(title) ?: 1
        val full = TrackMatch.clean(title); val b = base(title)
        return candidates.map { c ->
            val name = c.titles.maxOfOrNull { maxOf(TrackMatch.similarity(full, it), TrackMatch.similarity(b, base(it))) } ?: 0.0
            var s = name
            val cs = c.titles.mapNotNull { seasonIn(it) }.maxOrNull() ?: 1
            s += if (cs == wantSeason) 0.12 else -0.25
            val f = c.format
            s += when {
                movie -> if (f == "MOVIE") 0.1 else -0.1
                f in EPISODIC -> 0.06
                f == "MOVIE" || f == "SPECIAL" || f == "MUSIC" -> -0.3
                else -> -0.05 // OVA
            }
            if (year != null && c.year != null && season == null) s += if (c.year == year) 0.05 else if (kotlin.math.abs(c.year - year) >= 2) -0.06 else 0.0
            c to s
        }.filter { it.second >= MIN_SCORE }.maxByOrNull { it.second }?.first
    }

    /**
     * Moves straight-through episode [num] of [start] to the entry and number it belongs to: inside [start] as is;
     * past its end along the SEQUEL chain; or, when the source counted the earlier seasons too, back by the
     * PREQUEL chain's episodes. [node] reads one entry (network); null when it can't. Pure apart from [node].
     */
    fun place(start: Node, num: Int, node: (Int) -> Node?): Pair<Node, Int> {
        val eps = start.episodes
        if (num <= 0 || eps == null || num <= eps) return start to num
        // The source counts the earlier seasons too (season 2 listed as 13–24).
        var before = 0; var p = start.prequel; var hops = 0
        while (p != null && hops++ < MAX_HOPS) {
            val n = node(p) ?: break
            if (n.format !in EPISODIC || n.episodes == null) break
            before += n.episodes; p = n.prequel
        }
        if (before > 0 && num - before in 1..eps) return start to (num - before)
        // Straight through from this entry into its sequels.
        var cur = start; var rest = num; hops = 0
        while (hops++ < MAX_HOPS) {
            val e = cur.episodes ?: return cur to rest
            if (rest <= e) return cur to rest
            val next = cur.sequel?.let(node) ?: break
            if (next.format !in EPISODIC) break
            rest -= e; cur = next
        }
        return start to num
    }

    private const val FIELDS = "id idMal episodes format relations{edges{relationType node{id type format}}}"
    private val nodes = ConcurrentHashMap<Int, Node>()
    private val targets = ConcurrentHashMap<String, Target>()

    internal fun nodeOf(m: JSONObject?): Node? {
        m ?: return null
        val id = m.optInt("id").takeIf { it > 0 } ?: return null
        fun rel(kind: String) = m.optJSONObject("relations")?.optJSONArray("edges")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.firstOrNull { e ->
                e.optString("relationType") == kind && e.optJSONObject("node")?.optString("type") == "ANIME" &&
                    e.optJSONObject("node")?.optString("format") in EPISODIC
            }?.optJSONObject("node")?.optInt("id")?.takeIf { it > 0 }
        }
        return Node(id, m.optInt("idMal").takeIf { it > 0 }, m.optInt("episodes").takeIf { it > 0 }, m.optString("format").ifBlank { null }, rel("PREQUEL"), rel("SEQUEL"))
    }

    private fun node(client: OkHttpClient, id: Int): Node? = nodes[id] ?: runCatching {
        nodeOf(AniList.graphqlOrThrow(client, "query(\$id:Int){Media(id:\$id,type:ANIME){$FIELDS}}", JSONObject().put("id", id), null)?.optJSONObject("Media"))
    }.getOrNull()?.also { nodes[id] = it }

    /**
     * The MAL id and episode number to ask AniSkip for. [aniListId] / [malId] from the extension are used as given
     * (only the episode is placed); otherwise AniList is searched by [title]. Network; throws when AniList can't be
     * asked (the caller tries again), null when nothing matches.
     */
    fun target(client: OkHttpClient, title: String, year: Int?, aniListId: Int?, malId: Int?, season: Int?, num: Int, movie: Boolean = false): Target? {
        val key = "$title|$year|$aniListId|$malId|$season|$num"
        targets[key]?.let { return it }
        // The extension's own MAL id is trusted: when AniList can't place the episode it is asked as given.
        fun byId(field: String, id: Int): Node? = runCatching {
            nodeOf(AniList.graphqlOrThrow(client, "query(\$id:Int){Media($field:\$id,type:ANIME){$FIELDS}}", JSONObject().put("id", id), null)?.optJSONObject("Media"))
        }.getOrElse { if (malId != null) null else throw it }
        val start: Node? = when {
            aniListId != null -> byId("id", aniListId)
            malId != null -> byId("idMal", malId)
            else -> {
                val q = "query(\$s:String){Page(perPage:10){media(search:\$s,type:ANIME){id idMal format episodes startDate{year} title{romaji english native} synonyms}}}"
                val wanted = season ?: seasonIn(title)
                val media: JSONArray? = AniList.graphqlOrThrow(client, q, JSONObject().put("s", base(title)), null)?.optJSONObject("Page")?.optJSONArray("media")
                val cands = TrackMatch.candidates(media)
                var hops = 0
                // Some shows name later seasons by arc on AniList ("Demon Slayer: ... Entertainment District Arc"), so
                // "season 3" is no title there: take season 1 and follow its TV sequels.
                val best = pick(title, wanted, year, movie, cands)
                    ?: if (wanted != null && wanted > 1 && cands.none { c -> c.titles.any { seasonIn(it) == wanted } })
                        pick(base(title), 1, null, movie, cands)?.also { hops = wanted - 1 } else null
                best ?: return null
                var n = node(client, best.aniListId)
                repeat(hops) { n = n?.sequel?.let { node(client, it) } ?: n }
                n
            }
        }
        start ?: return malId?.let { Target(it, num) }
        nodes[start.aniListId] = start
        val (n, ep) = place(start, num) { node(client, it) }
        val t = if (n === start && malId != null) Target(malId, ep) else Target(n.malId ?: return malId?.let { Target(it, num) }, ep)
        targets[key] = t
        return t
    }

    internal fun resetForTests() { nodes.clear(); targets.clear() }
}
