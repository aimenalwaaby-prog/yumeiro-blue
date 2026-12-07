/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.anime.AniSkip
import dev.asfakul.yumeiro.online.anime.AnimeIds
import dev.asfakul.yumeiro.online.anime.AnimeSync
import dev.asfakul.yumeiro.online.anime.IntroDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * r37 item 22: intro / recap / outro times for downloaded episodes and movies, so Skip and auto-skip work offline.
 * When a download is queued, what to look the times up with (anime: MyAnimeList / AniList id or title + year and the
 * episode number; other shows and movies: IMDb id, season, episode) is kept on the item. Once the video is saved, the
 * worker asks AniSkip / IntroDB (the same services the online player uses) and writes every submission next to the
 * file ("Ep 1.mp4.skips.json", removed with the video). The player picks the submission that fits the file's length,
 * as online. Best effort: no times never fails a download.
 */
object OfflineSkips {
    data class Query(
        val anime: Boolean, val name: String, val year: Int?, val mal: Int?, val aniList: Int?,
        val imdb: String?, val episode: Int?, val season: Int?, val tvEpisode: Boolean,
    ) {
        fun json(): String = JSONObject().put("a", anime).put("n", name).put("y", year).put("m", mal).put("al", aniList)
            .put("i", imdb).put("e", episode).put("s", season).put("tv", tvEpisode).toString()
    }

    fun parse(text: String?): Query? = text?.let { t ->
        runCatching {
            val o = JSONObject(t)
            fun int(k: String) = if (o.isNull(k) || !o.has(k)) null else o.optInt(k)
            Query(o.optBoolean("a"), o.optString("n"), int("y"), int("m"), int("al"),
                o.optString("i").takeIf { !o.isNull("i") && it.isNotBlank() }, int("e"), int("s"), o.optBoolean("tv"))
        }.getOrNull()
    }

    /** What the online player would look up for [episode] of [detail] (same rules as [AnimeSync.load]); null = nothing to look up. Pure. */
    fun queryOf(detail: OnlineDetail, episode: OnlineEpisode?, index: Int): Query? {
        val anime = AnimeIds.isAnime(detail)
        val imdb = detail.imdbId?.takeIf { it.isNotBlank() && !anime && detail.kind != OnlineKind.LIVE }
        val num = AnimeSync.episodeNumber(episode, index)
        val tvEpisode = imdb != null && episode != null && detail.kind != OnlineKind.MOVIE
        if (anime) return if (num == null) null else Query(true, detail.name, detail.year, detail.malId, detail.aniListId, null, num, episode?.season, false)
        if (imdb == null) return null
        if (tvEpisode && episode?.episode == null) return null
        return Query(false, detail.name, detail.year, null, null, imdb, if (tvEpisode) episode?.episode else null, if (tvEpisode) episode?.season ?: 1 else null, tvEpisode)
    }

    /** The times file next to [video]. Its name starts with the video's, so deleting the download removes it. */
    fun fileOf(video: File): File = File(video.parentFile, video.name + ".skips.json")

    /** Looks the times up for [item] and saves them next to [video]. Returns true when times were saved. */
    suspend fun save(client: OkHttpClient, item: OnlineDownloads.Item, video: File): Boolean = withContext(Dispatchers.IO) {
        val q = parse(item.skipQuery) ?: return@withContext false
        val segs = runCatching {
            if (q.anime) {
                // r41 item 54: the same entry / episode placement as the online player.
                val t = dev.asfakul.yumeiro.online.anime.SkipMatch.target(client, q.name, q.year, q.aniList, q.mal, q.season?.takeIf { it > 0 }, q.episode ?: return@runCatching null)
                    ?: return@runCatching null
                AniSkip.fetch(client, t.malId, t.episode)
            } else IntroDb.fetch(client, q.imdb ?: return@runCatching null, q.season, q.episode)
        }.getOrNull()
        if (segs.isNullOrEmpty()) return@withContext false
        runCatching { fileOf(video).writeText(encode(segs)) }.isSuccess
    }

    /** Every saved submission for [video], or null when none were saved. */
    fun read(video: File): List<AniSkip.Segment>? = fileOf(video).takeIf { it.isFile }?.let { f -> runCatching { decode(f.readText()) }.getOrNull() }?.takeIf { it.isNotEmpty() }

    fun encode(segs: List<AniSkip.Segment>): String = JSONArray().apply {
        segs.forEach { s -> put(JSONObject().put("k", s.kind.name).put("s", s.startMs).put("e", s.endMs).put("l", s.episodeLengthMs)) }
    }.toString()

    fun decode(text: String): List<AniSkip.Segment> {
        val a = JSONArray(text)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val kind = runCatching { AniSkip.Kind.valueOf(o.optString("k")) }.getOrNull() ?: return@mapNotNull null
            val start = o.optLong("s", -1); val end = o.optLong("e", -1)
            if (start < 0 || end <= start) null else AniSkip.Segment(kind, start, end, o.optLong("l"))
        }
    }

    /** Key [AnimeSync] keeps the times of a playing download under. */
    fun keyOf(videoId: String) = "offline|$videoId"
}
