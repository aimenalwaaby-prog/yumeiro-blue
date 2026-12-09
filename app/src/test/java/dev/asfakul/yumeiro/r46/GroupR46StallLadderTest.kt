/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r46

import dev.asfakul.yumeiro.player.StallLadder
import dev.asfakul.yumeiro.player.StallLadder.Step
import dev.asfakul.yumeiro.player.StallWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r46 Q3: a stream stuck on a frame at opening is reopened, then handed over, then shown as an error; never frozen. */
class GroupR46StallLadderTest {
    @Test fun openingStallIsCaughtAfterEightSeconds() {
        assertEquals(8_000L, StallLadder.stuckMs(0L))
        assertEquals(8_000L, StallLadder.stuckMs(9_000L))
        assertEquals(25_000L, StallLadder.stuckMs(10_000L))
        val w = StallWatch()
        // first frame shown, buffer never grows: the first tick records the buffer, 7 more are not enough, the 8th is.
        repeat(8) { assertFalse(w.tick(true, true, true, 3_000L, StallLadder.stuckMs(1_000L))) }
        assertTrue(w.tick(true, true, true, 3_000L, StallLadder.stuckMs(1_000L)))
    }

    @Test fun growingBufferIsNotAStall() {
        val w = StallWatch()
        repeat(30) { assertFalse(w.tick(true, true, true, 1_000L + it * 500L, StallLadder.stuckMs(0L))) }
    }

    @Test fun ladderReopensThenHandsOverThenGivesUp() {
        assertEquals(Step.REOPEN, StallLadder.next(emptyList()))
        assertEquals(Step.NEXT_SOURCE, StallLadder.next(listOf(Step.REOPEN)))
        assertEquals(Step.GIVE_UP, StallLadder.next(listOf(Step.REOPEN), nextSourceFailed = true))
        assertEquals(Step.GIVE_UP, StallLadder.next(listOf(Step.REOPEN, Step.NEXT_SOURCE)))
    }
}
