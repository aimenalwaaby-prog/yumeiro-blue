/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r37 item 13: the intro / recap / outro stretches drawn on the video seek bar. The online player sets them
 * (AniSkip / IntroDB times for the playing episode) and clears them when it goes; other players show none.
 */
object SeekMarks {
    enum class Kind { INTRO, RECAP, OUTRO }
    data class Mark(val kind: Kind, val startMs: Long, val endMs: Long)

    private val _marks = MutableStateFlow<List<Mark>>(emptyList())
    val marks: StateFlow<List<Mark>> = _marks.asStateFlow()

    fun set(list: List<Mark>) { if (_marks.value != list) _marks.value = list }
    fun clear() = set(emptyList())

    /** Start and end of [m] as parts (0..1) of a video of [durationMs]; null when it can't be drawn. Pure. */
    fun span(m: Mark, durationMs: Long): Pair<Float, Float>? {
        if (durationMs <= SeekMath.UNKNOWN || m.endMs <= m.startMs) return null
        val s = (m.startMs.toFloat() / durationMs).coerceIn(0f, 1f)
        val e = (m.endMs.toFloat() / durationMs).coerceIn(0f, 1f)
        return if (e > s) s to e else null
    }
}
