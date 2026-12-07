/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.asfakul.yumeiro.stream.StarvationSafeLoadControl
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r37 item 23: a network stream keeps loading ahead. The old policy loaded to 50 s, then stopped until the buffer
 * drained under 20 s (the "load, stop, buffer, load again" cycle). The real DefaultLoadControl the app builds is used.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class StreamBufferPolicyTest {
    private val player = PlayerId.UNSET
    private val timeline = SinglePeriodTimeline(3_600_000_000L, true, false, false, null, MediaItem.fromUri("https://example.org/v.m3u8"))
    private fun at(bufferedS: Int) = LoadControl.Parameters(
        player, timeline, MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)), 0L, bufferedS * 1_000_000L, 1f, true, false, C.TIME_UNSET, C.TIME_UNSET,
    )

    private fun stream(): LoadControl = StarvationSafeLoadControl(StreamMediaFactory.loadControl(256, network = true)).also { it.onPrepared(player) }

    @Test fun streamNeverStopsToWaitForTheBufferToDrain() {
        val lc = stream()
        assertTrue(lc.shouldContinueLoading(at(10)))
        assertTrue("past the old 50 s ceiling it keeps loading", lc.shouldContinueLoading(at(60)))
        assertTrue("and never waits for the buffer to drain under a low mark", lc.shouldContinueLoading(at(35)))
        assertTrue(lc.shouldContinueLoading(at(240)))
    }

    @Test fun theMemoryBudgetIsTheOnlyLimitAndLoadingResumesAsSoonAsThereIsRoom() {
        val lc = stream()
        val alloc = lc.getAllocator(player)
        val budget = StreamMediaFactory.streamBudgetBytes(256)
        val held = (0 until budget / alloc.individualAllocationLength).map { alloc.allocate() }
        assertFalse("budget full: no more loading (memory stays capped)", lc.shouldContinueLoading(at(90)))
        // Playback consumed a little: loading goes on right away, without draining to a low mark first.
        held.take(4).forEach { alloc.release(it) }
        assertTrue(lc.shouldContinueLoading(at(90)))
        held.drop(4).forEach { alloc.release(it) }
    }

    @Test fun budgetsScaleWithTheHeapForEveryPhoneAndTv() {
        assertEquals(25 * 1024 * 1024, StreamMediaFactory.streamBudgetBytes(128))
        assertEquals(51 * 1024 * 1024, StreamMediaFactory.streamBudgetBytes(256))
        assertEquals(102 * 1024 * 1024, StreamMediaFactory.streamBudgetBytes(512))
        assertEquals("low-RAM floor", 24 * 1024 * 1024, StreamMediaFactory.streamBudgetBytes(64))
        assertEquals("ceiling", 128 * 1024 * 1024, StreamMediaFactory.streamBudgetBytes(2048))
        assertTrue("streams look further ahead than any jitter", StreamMediaFactory.STREAM_AHEAD_MS >= 300_000)
    }

    @Test fun localFilesKeepTheirShortBuffer() {
        val lc = StarvationSafeLoadControl(StreamMediaFactory.loadControl(256, network = false)).also { it.onPrepared(player) }
        assertFalse(lc.shouldContinueLoading(at(31)))
    }
}
