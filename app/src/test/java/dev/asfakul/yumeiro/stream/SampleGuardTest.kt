/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r34 item 8: the OOM on downloaded media (2.4.0-beta.8, 257 MB HeapByteBuffer in ExoPlayer:Playback). One sample
 * of a broken file may never reach the sample queue at hundreds of MB.
 */
@OptIn(UnstableApi::class)
class SampleGuardTest {
    private class Recorder : TrackOutput {
        var bytes = 0L
        val samples = ArrayList<Int>()
        override fun format(format: Format) {}
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val b = ByteArray(length); val n = input.read(b, 0, length); if (n > 0) bytes += n; return n
        }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) { data.skipBytes(length); bytes += length }
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) { samples += size }
    }

    /** An endless source: what a broken container looks like to the extractor. */
    private class Zeros(var left: Long) : DataReader {
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left <= 0) return C.RESULT_END_OF_INPUT
            val n = minOf(length.toLong(), left).toInt(); left -= n; return n
        }
    }

    private fun write(out: TrackOutput, total: Long) {
        val src = Zeros(total); var done = 0L
        while (done < total) { val n = out.sampleData(src, minOf(256 * 1024L, total - done).toInt(), false); done += n }
    }

    @Test fun aHugeMetadataSampleNeverReachesTheQueueAndTheTrackStops() {
        val rec = Recorder(); val cap = SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_METADATA)
        val g = GuardedTrackOutput(rec, cap, C.TRACK_TYPE_METADATA)
        write(g, 257_535_640L) // the size in the crash report
        g.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, 257_535_640, 0, null)
        assertTrue("queued ${rec.bytes} bytes", rec.bytes <= cap)
        assertEquals("no sample of garbage is committed", 0, rec.samples.size)
        // The track stays silent afterwards; nothing more is queued.
        write(g, 1000); g.sampleMetadata(1, 0, 1000, 0, null)
        assertEquals(0, rec.samples.size)
        assertTrue(rec.bytes <= cap)
    }

    @Test fun aHugeVideoSampleIsDroppedAndPlaybackGoesOn() {
        val rec = Recorder(); val cap = SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_VIDEO)
        val g = GuardedTrackOutput(rec, cap, C.TRACK_TYPE_VIDEO)
        write(g, 257_535_640L)
        g.sampleMetadata(0, C.BUFFER_FLAG_KEY_FRAME, 257_535_640, 0, null)
        assertEquals("the broken frame is not committed", emptyList<Int>(), rec.samples)
        assertTrue(rec.bytes <= cap)
        // The next ordinary frame passes untouched.
        write(g, 40_000); g.sampleMetadata(33_000, 0, 40_000, 0, null)
        assertEquals(listOf(40_000), rec.samples)
        assertEquals(cap + 40_000L, rec.bytes)
    }

    @Test fun theContainersLargestSampleClaimIsCappedForTheDecoder() {
        var seen: Format? = null
        val rec = object : TrackOutput by Recorder() { override fun format(format: Format) { seen = format } }
        val cap = SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_AUDIO)
        val g = GuardedTrackOutput(rec, cap, C.TRACK_TYPE_AUDIO)
        g.format(Format.Builder().setSampleMimeType("audio/mp4a-latm").setMaxInputSize(257_535_640).build())
        assertEquals(cap, seen?.maxInputSize)
        g.format(Format.Builder().setSampleMimeType("audio/mp4a-latm").setMaxInputSize(1_024).build())
        assertEquals(1_024, seen?.maxInputSize)
    }

    @Test fun theVideoCapFitsTheSmallestPlayerBuffer() {
        // A sample bigger than the buffer never finishes loading: the file would freeze.
        assertTrue(SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_VIDEO) <= StreamMediaFactory.bufferBudgetBytes(0))
    }

    @Test fun ordinarySamplesPassExactlyIncludingOffsets() {
        val rec = Recorder()
        val g = GuardedTrackOutput(rec, SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_AUDIO), C.TRACK_TYPE_AUDIO)
        // A laced block: three frames written at once, committed with decreasing offsets.
        write(g, 3_000)
        g.sampleMetadata(0, 0, 1000, 2000, null); g.sampleMetadata(1, 0, 1000, 1000, null); g.sampleMetadata(2, 0, 1000, 0, null)
        g.sampleData(ParsableByteArray(500), 500, TrackOutput.SAMPLE_DATA_PART_MAIN); g.sampleMetadata(3, 0, 500, 0, null)
        assertEquals(listOf(1000, 1000, 1000, 500), rec.samples)
        assertEquals(3_500L, rec.bytes)
    }

    @Test fun capsLeaveRoomForReal4kFrames() {
        assertTrue(SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_VIDEO) >= 12 * 1024 * 1024)
        assertTrue(SampleGuardExtractorsFactory.capFor(C.TRACK_TYPE_AUDIO) >= 1024 * 1024)
    }

    @Test fun localFilesGetAHeapCappedBuffer() {
        // Redmi Note 8: memoryClass 256 → 42 MB budget, far below the 257 MB a single bad sample asked for.
        assertTrue(StreamMediaFactory.bufferBudgetBytes(256) <= 64 * 1024 * 1024)
        assertTrue(StreamMediaFactory.LOCAL_MAX_MS <= 30_000)
    }
}
