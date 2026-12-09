/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import dev.asfakul.yumeiro.player.SingleStallLadder
import dev.asfakul.yumeiro.player.SingleStallLadder.Step
import dev.asfakul.yumeiro.player.StallWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r41 item 58: a website link frozen on one frame recovers by itself instead of sitting there forever. */
class SingleStallLadderTest {
    private fun walk(headers: Boolean, page: Boolean): List<Step> {
        val done = mutableListOf<Step>()
        while (done.lastOrNull() != Step.GIVE_UP) done += SingleStallLadder.next(done, headers, page)
        return done
    }

    @Test fun headersThenFreshLinkThenReopenThenTheCard() {
        assertEquals(listOf(Step.HEADERS, Step.HEADERS, Step.FRESH_LINK, Step.REOPEN, Step.GIVE_UP), walk(headers = true, page = true))
    }

    @Test fun noPageNoHeadersStillReopensOnceThenGivesUp() {
        assertEquals(listOf(Step.REOPEN, Step.GIVE_UP), walk(headers = false, page = false))
        assertEquals(listOf(Step.HEADERS, Step.HEADERS, Step.REOPEN, Step.GIVE_UP), walk(headers = true, page = false))
    }

    @Test fun theWatchFiresAfterTwelveStuckSecondsOnly() {
        val w = StallWatch(stuckMs = SingleStallLadder.STUCK_MS)
        val fired = (1..30).map { w.tick(buffering = true, firstFrame = true, online = true, bufferedPositionMs = 5_000L) }
        assertEquals(12, fired.indexOfFirst { it } )
        // A growing buffer is ordinary buffering.
        val g = StallWatch(stuckMs = SingleStallLadder.STUCK_MS)
        assertTrue((1..30).none { g.tick(true, true, true, it * 1_000L) })
    }

    @Test fun thePlayerWatchesSingleLinksAfterTheirFirstFrame() {
        val src = listOf("src/main/java/dev/asfakul/yumeiro/ui/screens/video/VideoPlayerModal.kt", "app/src/main/java/dev/asfakul/yumeiro/ui/screens/video/VideoPlayerModal.kt")
            .map(::File).first { it.exists() }.readText()
        assertTrue(src.contains("if (onFatalError == null && isNetworkStream) LaunchedEffect(video.id) {\n        val watch = dev.asfakul.yumeiro.player.StallWatch(stuckMs = dev.asfakul.yumeiro.player.SingleStallLadder.STUCK_MS)"))
    }
}
