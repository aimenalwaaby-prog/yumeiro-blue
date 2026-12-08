/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram

import dev.asfakul.yumeiro.meta.MediaDetailService
import dev.asfakul.yumeiro.meta.MediaDetails
import dev.asfakul.yumeiro.online.telegram.td.TgVideo

/**
 * r42 (owner: "the banner is not looks clear … show all the details"): what film or series a Telegram video is, read
 * from its caption and file name, so the banner can draw the provider's sharp backdrop and the facts, score and
 * overview of the title ([MediaDetailService]). Yumeiro's own reader; nothing here comes from another player.
 *
 * "Dune.Part.Two.2024.2160p.WEB-DL.DDP5.1.mkv" → Dune Part Two (2024), a film.
 * "[SubsPlease] Frieren - 12 (1080p).mkv" → Frieren, episode 12. "The Bear S03E04 720p" → The Bear, season 3 episode 4.
 * Pure; unit tested (R42TgTitleTest).
 */
object TgTitle {
    data class Guess(val title: String, val year: Int?, val season: Int?, val episode: Int?) {
        val series: Boolean get() = season != null || episode != null
    }

    private val EXT = Regex("""\.(mkv|mp4|m4v|avi|mov|webm|ts|wmv|flv|3gp)$""", RegexOption.IGNORE_CASE)
    private val URL = Regex("""(https?://|www\.|t\.me/)\S+""", RegexOption.IGNORE_CASE)
    private val HANDLE = Regex("""(^|\s)[@#][\p{L}\p{N}_]+""")
    private val SXE = Regex("""\bS(\d{1,2})\s?[ .\-]?\s?E[Pp]?(\d{1,4})\b""", RegexOption.IGNORE_CASE)
    private val NXN = Regex("""\b(\d{1,2})x(\d{2,3})\b""")
    private val SEASON = Regex("""\b(?:Season|Saison|Staffel|S)\s?(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val EPISODE = Regex("""\b(?:Episode|Ep|E)\.?\s?(\d{1,4})\b""", RegexOption.IGNORE_CASE)
    /** An anime release's " - 12" after the title. */
    private val DASH_EP = Regex("""\s-\s(\d{1,4})(?:v\d)?(?=\s|$|\()""")
    private val YEAR = Regex("""(?<![\d])(19[2-9]\d|20[0-4]\d)(?![\d])""")
    /** Release talk that ends a title. Words that are also title words ("Web", "Complete", "English") are left out. */
    private val TAGS = Regex(
        "\\b(2160p|1440p|1080p|1080i|720p|576p|480p|360p|4k|uhd|hdr10\\+?|hdr|dolby ?vision|x26[45]|h\\.?26[45]|hevc|av1|" +
            "web[ .-]?dl|web[ .-]?rip|blu[ .-]?ray|bdrip|brrip|remux|hdrip|dvdrip|hdtv|hdcam|hdts|" +
            "aac\\d?(\\.\\d)?|ac3|eac3|ddp\\d?(\\.\\d)?|dd5(\\.1)?|dts(-hd)?|atmos|truehd|10 ?bit|" +
            "dual[ .-]?audio|hindi|tamil|telugu|bangla|bengali|esubs?|msubs?|subbed|dubbed|" +
            "proper|repack|extended cut|uncut|unrated|amzn|dsnp|hmax|atvp|full ?movie)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val LEAD_TAG = Regex("""^\s*[\[({][^\])}]{1,40}[\])}]\s*""")
    private val WORD_SEP = Regex("""(?<=\p{L}|\d{4}|\))[._](?=\p{L}|\d)""")
    private val SPACES = Regex("""\s+""")
    private val BRACKETED = Regex("""[\[({][^\])}]*[\])}]?""")
    private val CLOSERS = Regex("""[\])}]""")
    private val GENERIC = setOf("video", "videos", "movie", "film", "episode", "clip", "trailer", "untitled", "new", "telegram", "file")

    /** The best guess from [caption] and [fileName]: the one that names a year or an episode, else the caption's. */
    fun guess(fileName: String, caption: String): Guess? {
        val fromCaption = caption.lineSequence().map { it.trim() }.firstOrNull { line -> line.count { it.isLetter() } >= 2 && !URL.matches(line) }
            ?.let { read(it) }
        val fromName = read(fileName)
        return when {
            fromName != null && (fromName.year != null || fromName.series) && (fromCaption == null || (fromCaption.year == null && !fromCaption.series)) -> fromName
            else -> fromCaption ?: fromName
        }
    }

    /** One line (a caption's first line, or a file name) → its title, year and episode; null when no title is left. */
    fun read(raw: String): Guess? {
        var s = EXT.replace(raw.trim(), "")
        s = URL.replace(s, " ")
        s = HANDLE.replace(s, " ")
        // Pictures and symbols (emoji, ★, ▶) say nothing about the title.
        s = buildString { s.forEach { ch -> val t = Character.getType(ch); append(if (t == Character.OTHER_SYMBOL.toInt() || t == Character.SURROGATE.toInt() || t == Character.MATH_SYMBOL.toInt()) ' ' else ch) } }
        // A release group or site in brackets at the very start: "[SubsPlease] …", "(www.site) …".
        s = LEAD_TAG.replace(s, "")
        // Dots and underscores between words are spaces ("Dune.Part.Two"); a dot in "5.1" is not.
        s = WORD_SEP.replace(s, " ").replace('_', ' ')
        s = SPACES.replace(s, " ").trim()

        var season: Int? = null; var episode: Int? = null
        val cuts = mutableListOf<Int>()
        SXE.find(s)?.let { m -> season = m.groupValues[1].toInt(); episode = m.groupValues[2].toInt(); cuts += m.range.first }
            ?: NXN.find(s)?.let { m -> season = m.groupValues[1].toInt(); episode = m.groupValues[2].toInt(); cuts += m.range.first }
        if (season == null) SEASON.find(s)?.takeIf { it.range.first > 0 }?.let { m -> season = m.groupValues[1].toInt(); cuts += m.range.first }
        if (episode == null) EPISODE.find(s)?.takeIf { it.range.first > 0 }?.let { m -> episode = m.groupValues[1].toInt(); cuts += m.range.first }
        if (episode == null) DASH_EP.find(s)?.let { m -> episode = m.groupValues[1].toInt(); cuts += m.range.first }
        // A year after the title (never the first word: "2012" and "1917" are titles too).
        // The last year when there are two ("Blade Runner 2049 (2017)": the title holds the first).
        val yearHit = YEAR.findAll(s).lastOrNull { it.range.first > 0 && s.substring(0, it.range.first).any { c -> c.isLetterOrDigit() } }
        yearHit?.let { cuts += it.range.first }
        TAGS.findAll(s).firstOrNull { it.range.first > 0 }?.let { cuts += it.range.first }
        val end = cuts.minOrNull() ?: s.length
        var title = s.substring(0, end)
        // Whatever bracket is still open or closed is release talk; cut it out with its content.
        title = CLOSERS.replace(BRACKETED.replace(title, " "), " ")
        title = SPACES.replace(title, " ").trim().trim('-', '–', '—', '|', ':', '·', '.', ',', '~', '/', '+', ' ')
        if (TAGS.replace(title, "").count { it.isLetterOrDigit() } < 2 || title.lowercase() in GENERIC) return null
        return Guess(title, yearHit?.value?.toInt(), season, episode)
    }

    /**
     * The details request for [v]: a film for a long video without episode marks, a series with them. Short clips,
     * music and voice notes ask nothing (they are rarely a film, and a wrong match is worse than none).
     */
    fun request(v: TgVideo): MediaDetailService.Request? {
        if (v.audio) return null
        val g = guess(v.name, v.caption) ?: return null
        if (!g.series && v.durationSec in 1 until MIN_FILM_SEC) return null
        if (g.series && v.durationSec in 1 until MIN_EPISODE_SEC) return null
        return MediaDetailService.Request(if (g.series) MediaDetails.Kind.SERIES else MediaDetails.Kind.MOVIE, g.title, g.year)
    }

    const val MIN_FILM_SEC = 40 * 60
    const val MIN_EPISODE_SEC = 8 * 60
}
