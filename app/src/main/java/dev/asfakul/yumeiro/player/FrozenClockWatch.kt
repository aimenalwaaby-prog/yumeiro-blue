/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * r39 item 44: the frozen frame with no error. The player wants to play, has the data to play, and the clock does
 * not move: READY with play on (an audio sink or decoder that wedged, a broken discontinuity), or BUFFERING with
 * seconds of media already buffered ahead (a renderer that never becomes ready). Neither [StallWatch] (it waits for
 * a buffer that stops growing) nor [BlackFrameWatchdog] (it needs a moving clock) sees it, and Media3's own stuck
 * detector needs an empty buffer, so the picture used to sit frozen with no way out but another profile picked by
 * hand. VyseTV's buffering-stall and resume-stall policies watch the same hole (behaviour studied, nothing copied).
 *
 * Fed once a second. The ladder, each step once while the clock stays frozen:
 *  1. [Action.NUDGE] after [nudgeAfterMs]: seek a little back. A seek to the very same position can be skipped by
 *     the player without flushing anything, so it must move.
 *  2. [Action.RETRY] [retryAfterMs] later: reopen the same source (the next header variant for a plain link).
 *  3. [Action.ROTATE] [rotateAfterMs] after that: hand over to the next source, or show the one error card.
 * A starved buffer (less than [minAheadMs] ahead) is ordinary buffering and is left to the loader and [StallWatch].
 *
 * r41 item 58: the ladder only starts over after [recoveredAfterTicks] moving ticks in a row (real playback). A
 * reopen or a nudge moves the clock once by itself, and one such tick used to reset the ladder, so a stream that
 * froze again right away looped nudge → reopen forever and never reached the next source.
 */
class FrozenClockWatch(
    private val nudgeAfterMs: Long = 4_000L,
    private val retryAfterMs: Long = 6_000L,
    private val rotateAfterMs: Long = 8_000L,
    private val minAheadMs: Long = 4_500L,
    private val epsilonMs: Long = 250L,
    private val tickMs: Long = 1_000L,
    private val recoveredAfterTicks: Int = 3,
) {
    enum class Action { NONE, NUDGE, RETRY, ROTATE }

    private var lastPos = Long.MIN_VALUE
    private var frozenMs = 0L
    private var step = 0
    private var movingTicks = 0

    fun reset() { lastPos = Long.MIN_VALUE; frozenMs = 0L; step = 0; movingTicks = 0 }

    /**
     * @param wantsToPlay play is on and nothing (resolving, waiting for the network, a dialog) holds it back
     * @param ready the player is READY; false = BUFFERING (any other state resets)
     * @param buffering the player is BUFFERING
     * @param bufferedAheadMs buffered position minus position
     */
    fun tick(wantsToPlay: Boolean, ready: Boolean, buffering: Boolean, positionMs: Long, bufferedAheadMs: Long): Action {
        val moved = lastPos == Long.MIN_VALUE || positionMs > lastPos + epsilonMs || positionMs < lastPos - epsilonMs
        val held = wantsToPlay && (ready || (buffering && bufferedAheadMs >= minAheadMs))
        if (moved) { lastPos = positionMs; if (++movingTicks >= recoveredAfterTicks) step = 0 } else if (held) movingTicks = 0
        if (!held || moved) {
            // A frozen spell resumes where the ladder stopped until playback really came back.
            if (step == 0 || movingTicks >= recoveredAfterTicks) frozenMs = 0L else frozenMs = ladderStartMs(step)
            return Action.NONE
        }
        frozenMs += tickMs
        return when {
            step == 0 && frozenMs >= nudgeAfterMs -> { step = 1; Action.NUDGE }
            step == 1 && frozenMs >= nudgeAfterMs + retryAfterMs -> { step = 2; Action.RETRY }
            step == 2 && frozenMs >= nudgeAfterMs + retryAfterMs + rotateAfterMs -> { step = 3; Action.ROTATE }
            else -> Action.NONE
        }
    }

    /** Frozen time at which [step] was reached, so a short move doesn't restart the wait for the next step. */
    private fun ladderStartMs(step: Int): Long = when (step) {
        1 -> nudgeAfterMs
        2 -> nudgeAfterMs + retryAfterMs
        else -> nudgeAfterMs + retryAfterMs + rotateAfterMs
    }

    companion object {
        /** The nudge seek: a little back, never below zero (see the class note). */
        const val NUDGE_BACK_MS = 250L
        fun nudgeTarget(positionMs: Long): Long = (positionMs - NUDGE_BACK_MS).coerceAtLeast(0L)
    }
}
