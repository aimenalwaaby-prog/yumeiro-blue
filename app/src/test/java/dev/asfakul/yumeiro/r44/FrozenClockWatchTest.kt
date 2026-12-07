/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.player.FrozenClockWatch
import dev.asfakul.yumeiro.player.FrozenClockWatch.Action
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** r39 item 44: the frozen-clock ladder (pure), and the profile picker is gone from the watch page. */
class FrozenClockWatchTest {
    private fun run(w: FrozenClockWatch, ticks: Int, ready: Boolean = true, buffering: Boolean = false, ahead: Long = 10_000L, pos: Long = 5_000L) =
        (1..ticks).map { w.tick(wantsToPlay = true, ready = ready, buffering = buffering, positionMs = pos, bufferedAheadMs = ahead) }

    @Test fun readyWithAStoppedClockNudgesThenReopensThenRotates() {
        val w = FrozenClockWatch()
        val a = run(w, 20)
        assertEquals(Action.NUDGE, a[4]) // first tick sets the baseline, four frozen seconds later
        assertEquals(Action.RETRY, a[10])
        assertEquals(Action.ROTATE, a[18])
        assertEquals(3, a.count { it != Action.NONE })
    }

    @Test fun bufferingWithMediaAheadCountsAStarvedBufferDoesNot() {
        assertEquals(Action.NUDGE, run(FrozenClockWatch(), 6, ready = false, buffering = true, ahead = 8_000L)[4])
        assertEquals(0, run(FrozenClockWatch(), 30, ready = false, buffering = true, ahead = 1_000L).count { it != Action.NONE })
    }

    @Test fun aMovingClockOrPauseNeverFires() {
        val w = FrozenClockWatch()
        assertEquals(0, (1..30).count { w.tick(true, true, false, it * 1_000L, 10_000L) != Action.NONE })
        val p = FrozenClockWatch()
        assertEquals(0, (1..30).count { p.tick(false, true, false, 5_000L, 10_000L) != Action.NONE })
    }

    @Test fun progressAfterANudgeStartsOver() {
        val w = FrozenClockWatch()
        assertEquals(Action.NUDGE, run(w, 5)[4])
        w.tick(true, true, false, 7_000L, 10_000L) // plays again
        assertEquals(Action.NUDGE, run(w, 6, pos = 7_000L)[3]) // the moving tick already set the baseline
    }

    @Test fun theNudgeSeekMoves() {
        assertEquals(4_750L, FrozenClockWatch.nudgeTarget(5_000L))
        assertEquals(0L, FrozenClockWatch.nudgeTarget(100L))
    }

    @Test fun noProfilePickerOnTheWatchPage() {
        val s = File("src/main/java/dev/asfakul/yumeiro/ui/screens/watch/StreamWatchPanel.kt").readText()
        assertEquals(false, s.contains("stream_server_mode") || s.contains("openWithMode") || s.contains("R.string.open_it_as"))
    }
}
