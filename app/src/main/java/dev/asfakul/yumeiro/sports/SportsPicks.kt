/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sports

import dev.asfakul.yumeiro.sports.SportsScores.Sport
import java.time.LocalDate

/**
 * r34 item 24: Sports picks several sports and several days at once (two icon menus instead of two chip rows).
 * Pure so the rules are tested without a screen.
 */
object SportsPicks {
    /** Adds or removes [item]; the last pick can't be removed (there is always something to show). */
    fun <T> toggle(picked: Set<T>, item: T): Set<T> = if (item in picked) (picked - item).ifEmpty { picked } else picked + item

    /** Every (sport, day offset) to load: days in order, sports in tab order. */
    fun pairs(sports: Set<Sport>, days: Set<Int>): List<Pair<Sport, Int>> =
        days.sorted().flatMap { d -> Sport.entries.filter { it in sports }.map { it to d } }

    /** One heading and its matches. [day] is the board's day (rows show a date when a match falls on another). */
    data class Section(val title: String, val sport: Sport, val day: LocalDate, val matches: List<SportsScores.Match>)

    /**
     * The boards (already in [pairs] order) as one list. A league name gets the sport and/or day in front only
     * when more than one is picked, so a single pick reads exactly as before.
     */
    fun sections(
        boards: List<SportsScores.Board>, multiSport: Boolean, multiDay: Boolean,
        sportName: (Sport) -> String, dayName: (LocalDate) -> String,
    ): List<Section> = boards.flatMap { b ->
        b.leagues.map { l ->
            val prefix = listOfNotNull(if (multiDay) dayName(b.day) else null, if (multiSport) sportName(b.sport) else null)
            Section((prefix + l.name).joinToString(" · "), b.sport, b.day, l.matches)
        }
    }

    /** The source line for several boards: every feed once, the oldest answer time, stale/fallback if any is. */
    data class Status(val sources: List<SportsScores.Source>, val fetchedAt: Long, val fallback: Boolean, val stale: Boolean, val liveCount: Int)

    fun status(boards: List<SportsScores.Board>): Status? = if (boards.isEmpty()) null else Status(
        boards.flatMap { it.sources }.distinct(), boards.minOf { it.fetchedAt },
        boards.any { it.fallback }, boards.any { it.stale }, boards.sumOf { it.liveCount },
    )

    /** Today's live games keep the page refreshing; nothing polls otherwise. */
    fun refreshEveryMs(boards: List<SportsScores.Board>, today: LocalDate): Long? =
        boards.firstNotNullOfOrNull { SportsScores.refreshEveryMs(it, today) }

    /** Saved form ("football,cricket" / "0,1") so the picks survive rotation and process death. */
    fun encode(items: Collection<Any>): String = items.joinToString(",")
    fun sportsOf(saved: String): Set<Sport> = saved.split(',').mapNotNull { id -> Sport.entries.firstOrNull { it.id == id } }.toSet().ifEmpty { setOf(Sport.FOOTBALL) }
    fun daysOf(saved: String): Set<Int> = saved.split(',').mapNotNull { it.trim().toIntOrNull()?.takeIf { d -> d in DAYS } }.toSet().ifEmpty { setOf(0) }

    /** The days the menu offers: three back, a week ahead. */
    val DAYS: IntRange = -3..7
}

/** r34 item 25: the text a match is shared with: who, score or kick-off, league, where to watch, and the match link. */
object SportsShare {
    data class Labels(val watch: String, val tv: String, val streaming: String)

    fun text(m: SportsScores.Match, league: String, sportName: String, whenText: String, labels: Labels): String = buildString {
        val a = m.sides.getOrNull(0); val b = m.sides.getOrNull(1)
        if (a != null && b != null) {
            if (a.score != null && b.score != null) append(a.name).append(' ').append(a.score).append(" – ").append(b.score).append(' ').append(b.name)
            else append(a.name).append(" vs ").append(b.name)
        }
        val status = m.detail.ifEmpty { m.note }
        if (status.isNotEmpty()) append(" · ").append(status)
        append('\n').append(listOf(sportName, league, whenText).filter { it.isNotBlank() }.joinToString(" · "))
        if (m.watch.isNotEmpty()) {
            append('\n').append(labels.watch).append(": ")
            append(m.watch.joinToString(", ") { "${it.name} (${if (it.streaming) labels.streaming else labels.tv})" })
        }
        m.link?.let { append('\n').append(it) }
    }
}
