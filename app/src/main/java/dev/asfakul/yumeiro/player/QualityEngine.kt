/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import dev.asfakul.yumeiro.stream.StreamRequest

/**
 * Round 13: a quality selector for every video, including YouTube.
 *
 * Streams with an adaptive ladder (most HLS / DASH) list their own renditions as player tracks.
 * For everything else this engine builds the list itself:
 *  - YouTube: every resolution YouTube offers for the video (144p up to 4K), each opened as its
 *    own stream at the same position;
 *  - extension sources: the other sources of the same episode, grouped by resolution, so picking
 *    "720p" moves to the best 720p source;
 *  - anything with a single fixed stream: the one quality it really has, labelled honestly.
 *
 * Round 2 (14): the round-13 claim "streams without quality options get Yumeiro's own ladder" was
 * not true: a single stream still showed one option, YouTube only worked when the request was
 * tagged as YouTube, and local videos had nothing. Now:
 *  - YouTube heights come from [dev.asfakul.yumeiro.online.download.YtDownloads.options], the same
 *    list the download sheet shows (one source of truth), plus any playable stream height;
 *  - a YouTube video is recognised from its page or stream URL, tagged or not;
 *  - when a video really has one rendition (or the source list has one height), the engine adds
 *    its own levels: lower ones scaled down on the GPU (media3 Presentation) and one level up
 *    scaled with Anime4K sharpening. They are labelled "Scaled by Yumeiro" / "Upscaled by Yumeiro"
 *    so nobody mistakes them for the source's own renditions.
 */
object QualityEngine {
    /** One choice. [open] returns a new request to play, or null when it switched by itself. */
    class Alt(
        val label: String, val height: Int, val note: String? = null, val current: Boolean = false,
        /** Round 2: a level the engine renders from the playing stream (no reload); null = a real rendition. */
        val engineHeight: Int? = null,
        val upscale: Boolean = false,
        /** R15: [open] switches by itself (another Yumix source) and returns null on success. */
        val selfSwitch: Boolean = false,
        val open: suspend (Context, Long) -> StreamRequest?,
    )

    /** Alternatives for [request] (off the main thread). Empty = nothing beyond the stream's own tracks. */
    suspend fun alternatives(context: Context, request: StreamRequest?, currentHeight: Int, engineHeight: Int? = null): List<Alt> {
        val id = request?.let { youTubeId(it) }
        val real = when {
            id != null -> youTube(context, id, currentHeight)
            request != null -> online(currentHeight)
            else -> emptyList()
        }
        if (real.size >= 2) return real
        return engine(currentHeight, engineHeight)
    }

    /**
     * BUG-4 (F1): the request the quality list is built for. YouTube plays from a local DASH
     * manifest (`file://…/yt/<id>_<itag>.mpd`), so "is the player URI a network URL" was false and
     * the list got no request at all: only the playing height + engine levels, while the download
     * sheet listed every resolution. The request registered for the player URI (it carries the
     * YouTube page URL) wins; the bare fallback request is only used for real network URIs, so a
     * local file never borrows a stale online session's sources. Pure → unit-tested.
     */
    internal fun requestForList(registered: StreamRequest?, fallback: StreamRequest, networkUri: Boolean): StreamRequest? =
        registered ?: fallback.takeIf { networkUri }

    internal fun youTubeId(r: StreamRequest): String? =
        listOfNotNull(r.pageUrl, r.url).firstNotNullOfOrNull { u ->
            if (r.group == "YouTube" || dev.asfakul.yumeiro.stream.PlatformRules.isYouTube(u)) runCatching { dev.asfakul.yumeiro.youtube.YouTube.idFrom(u) }.getOrNull() else null
        }

    /** The playing rendition plus the engine's own levels; [selected] = the engine level in use. */
    internal fun engine(sourceHeight: Int, selected: Int?): List<Alt> {
        if (sourceHeight <= 0) return emptyList()
        val src = snap(sourceHeight)
        val levels = engineLevels(src)
        return levels.map { h ->
            when {
                h == src -> Alt(label(h), h, note = "Original from the source", current = selected == null) { _, _ -> null }
                h > src -> Alt(label(h), h, note = tr(R.string.upscaled_by_yumeiro_anime4k, "Upscaled by Yumeiro (Anime4K)"), current = selected == h, engineHeight = h, upscale = true) { _, _ -> null }
                else -> Alt(label(h), h, note = tr(R.string.scaled_by_yumeiro_uses_less_gpu, "Scaled by Yumeiro (uses less GPU, same data)"), current = selected == h, engineHeight = h) { _, _ -> null }
            }
        }
    }

    /** Source height → offered heights, highest first: one step up (to 4K at most), the source, up to 4 steps down. Pure. */
    internal fun engineLevels(src: Int): List<Int> {
        val std = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160)
        val up = std.firstOrNull { it > src && it <= src * 2 }
        val down = std.filter { it < src }.sortedDescending().take(4)
        return listOfNotNull(up) + src + down
    }

    private suspend fun youTube(context: Context, id: String, currentHeight: Int): List<Alt> {
        val info = runCatching { dev.asfakul.yumeiro.youtube.YouTube.info(context, id, false) }.getOrNull() ?: return emptyList()
        // Same list as the download sheet (one source of truth), plus anything playable it skips.
        val extra = info.videoOnlyStreams.filter { it.isUrl }.map { dev.asfakul.yumeiro.youtube.YouTubeStreams.qualityLine(it) } + info.videoStreams.filter { it.isUrl }.map { dev.asfakul.yumeiro.youtube.YouTubeStreams.qualityLine(it) }
        return youTubeLadder(dev.asfakul.yumeiro.online.download.YtDownloads.options(info), extra).map { h ->
            // R15: the full download list stays (one source of truth), but a height this device can't
            // decode in hardware says what it will really play instead of stalling into a timeout.
            val plays = runCatching { dev.asfakul.yumeiro.youtube.YouTubeStreams.pickVideo(info, h)?.let { dev.asfakul.yumeiro.youtube.YouTubeStreams.qualityLine(it) } }.getOrNull()?.let { snap(it) }
            val note = if (plays != null && plays < h) "Plays as ${label(plays)} here: this device has no hardware decoder for ${label(h)}" else null
            Alt(label(h), h, note = note, current = h == currentHeight) { c, _ -> dev.asfakul.yumeiro.youtube.YouTubeStreams.videoRequest(c, id, maxHeight = h) }
        }
    }

    private fun online(currentHeight: Int): List<Alt> {
        val s = dev.asfakul.yumeiro.online.OnlineSession.state.value ?: return emptyList()
        if (s.phase != dev.asfakul.yumeiro.online.OnlineSession.Phase.PLAYING) return emptyList()
        val byHeight = onlineHeights(s.links)
        if (byHeight.size < 2) return emptyList()
        val playing = s.link?.quality
        return byHeight.keys.sortedDescending().map { h ->
            val all = byHeight.getValue(h)
            val first = all.firstOrNull { it.value.url !in s.failed } ?: all.first()
            val failedOnly = all.all { it.value.url in s.failed }
            Alt(label(h), h, note = first.value.name.ifBlank { first.value.source } + if (failedOnly) " · failed earlier, will retry" else "", current = (playing != null && h == snap(playing)) || (playing == null && h == currentHeight), selfSwitch = true) { c, pos ->
                val cur = dev.asfakul.yumeiro.online.OnlineSession.state.value
                val i = cur?.links?.indexOfFirst { it.url == first.value.url } ?: -1
                if (i >= 0) dev.asfakul.yumeiro.online.OnlineSession.switchSource(c, i, pos)
                null
            }
        }
    }

    /**
     * Sources grouped by the height they state. R15: every height the sources have (the download
     * sheet lists them all); a height whose only sources failed earlier is still offered and retried
     * when picked. BUG-4 (F5): 400 is CloudStream's `Qualities.Unknown` (OnlineLink.qualityLabel shows
     * it as no quality), but it passed the 144..4320 range and became an invented "400p" row. Pure.
     */
    internal fun onlineHeights(links: List<dev.asfakul.yumeiro.online.OnlineLink>): Map<Int, List<IndexedValue<dev.asfakul.yumeiro.online.OnlineLink>>> =
        links.withIndex()
            .filter { (_, l) -> !l.audioOnly && l.quality in 144..4320 && l.quality != UNKNOWN_QUALITY }
            .groupBy { snap(it.value.quality) }

    /** CloudStream `Qualities.Unknown.value`. */
    private const val UNKNOWN_QUALITY = 400

    /**
     * R15: the stream's own track ladder plus every real alternative (downloader heights for
     * YouTube, other sources for Yumix) whose height the ladder doesn't have. Engine levels are
     * only for streams without a ladder. Pure → unit-tested.
     */
    internal fun extraHeights(trackHeights: List<Int>, alts: List<Alt>): List<Alt> {
        val have = trackHeights.map { snap(it) }.toSet()
        return alts.filter { it.engineHeight == null && it.note != "Original from the source" && snap(it.height) !in have }
    }

    /** The download sheet's video heights (+ playable extras), highest first. Pure → unit-tested. */
    internal fun youTubeLadder(choices: List<dev.asfakul.yumeiro.online.download.YtDownloadOptions.Choice>, extra: List<Int> = emptyList()): List<Int> =
        ladder(choices.filter { !it.audioOnly }.map { it.height } + extra)

    /** Distinct, sensible heights, highest first. Pure → unit-tested. */
    internal fun ladder(heights: List<Int>): List<Int> =
        heights.filter { it in 100..4320 }.map { snap(it) }.distinct().sortedDescending()

    /** 1072 → 1080, 718 → 720 (YouTube's odd crops). */
    internal fun snap(h: Int): Int = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320).minByOrNull { kotlin.math.abs(it - h) }?.takeIf { kotlin.math.abs(it - h) <= 24 } ?: h

    fun label(h: Int): String = when (h) { 2160 -> "2160p (4K)"; 4320 -> "4320p (8K)"; 1440 -> "1440p (2K)"; else -> "${h}p" }
}
