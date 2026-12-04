/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/**
 * R29 (seek bug): the probe that decides whether a saved video needs a seek index, and the clock that keeps a
 * remuxed TS file's timestamps continuous. Real box layouts, built byte by byte.
 */
class SeekIndexTest {
    private fun box(type: String, payload: ByteArray = ByteArray(8)): ByteArray =
        ByteBuffer.allocate(8 + payload.size).putInt(8 + payload.size).put(type.toByteArray(Charsets.US_ASCII)).put(payload).array()

    /** A version-0 `sidx` with one reference of [refSize] bytes starting right after it. */
    private fun sidx(refSize: Int): ByteArray {
        val p = ByteBuffer.allocate(4 + 4 + 4 + 4 + 4 + 2 + 2 + 12)
        p.putInt(0) // version 0, flags
        p.putInt(1) // reference_ID
        p.putInt(1000) // timescale
        p.putInt(0) // earliest_presentation_time
        p.putInt(0) // first_offset
        p.putShort(0) // reserved
        p.putShort(1) // reference_count
        p.putInt(refSize and 0x7fffffff) // reference_type 0 + referenced_size
        p.putInt(1000) // subsegment_duration
        p.putInt(0x90000000.toInt()) // starts_with_SAP, SAP type
        return box("sidx", p.array())
    }

    private fun file(vararg parts: ByteArray): File {
        val out = ByteArrayOutputStream(); parts.forEach { out.write(it) }
        return File.createTempFile("seekindex", ".mp4").apply { deleteOnExit(); writeBytes(out.toByteArray()) }
    }

    @Test fun plainMp4IsIndexed() {
        val f = file(box("ftyp"), box("moov", ByteArray(64)), box("mdat", ByteArray(4000)))
        assertEquals(SeekIndex.Kind.INDEXED, SeekIndex.probe(f))
    }

    @Test fun fragmentsWithoutIndexAreFragmented() {
        // What an EXT-X-MAP HLS download used to be: init segment, then moof+mdat pairs.
        val frag = box("moof", ByteArray(40)) + box("mdat", ByteArray(2000))
        val f = file(box("ftyp"), box("moov", ByteArray(64)), frag, frag, frag)
        assertEquals(SeekIndex.Kind.FRAGMENTED, SeekIndex.probe(f))
        // Even with a trailing mfra, Media3's fragmented extractor has nothing to seek with.
        val g = file(box("ftyp"), box("moov", ByteArray(64)), frag, frag, box("mfra", ByteArray(16)))
        assertEquals(SeekIndex.Kind.FRAGMENTED, SeekIndex.probe(g))
    }

    @Test fun aSidxThatCoversTheFileIsIndexed() {
        val frag = box("moof", ByteArray(40)) + box("mdat", ByteArray(2000))
        val all = frag + frag
        val f = file(box("ftyp"), box("moov", ByteArray(64)), sidx(all.size), all)
        assertEquals(SeekIndex.Kind.INDEXED, SeekIndex.probe(f))
    }

    @Test fun aSidxForTheFirstFragmentOnlyIsNotEnough() {
        // One DASH representation's index saved in front of many more fragments than it lists.
        val frag = box("moof", ByteArray(40)) + box("mdat", ByteArray(20_000))
        val f = file(box("ftyp"), box("moov", ByteArray(64)), sidx(frag.size), frag, frag, frag, frag)
        assertEquals(SeekIndex.Kind.FRAGMENTED, SeekIndex.probe(f))
    }

    @Test fun transportStreamAndOthers() {
        val ts = ByteArray(188 * 4) { if (it % 188 == 0) 0x47 else 0x11 }
        assertEquals(SeekIndex.Kind.MPEG_TS, SeekIndex.probe(file(ts)))
        val mkv = byteArrayOf(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()) + ByteArray(400)
        assertEquals(SeekIndex.Kind.OTHER, SeekIndex.probe(file(mkv)))
        val blob = ByteArray(3000) { (it % 251).toByte() }
        assertEquals(SeekIndex.Kind.OTHER, SeekIndex.probe(file(blob)))
        assertEquals(SeekIndex.Kind.OTHER, SeekIndex.probe(File("/nonexistent/x.mp4")))
    }

    @Test fun ensureLeavesIndexedFilesAlone() {
        val f = file(box("ftyp"), box("moov", ByteArray(64)), box("mdat", ByteArray(4000)))
        val before = f.readBytes()
        assertEquals(null, SeekIndex.ensure(f, freeBytes = -1L))
        assertTrue(before.contentEquals(f.readBytes()))
    }

    @Test fun trackClockKeepsBFrameOrderAndFoldsRestarts() {
        val c = MediaMux.TrackClock()
        // 25 fps with B-frame reordering (presentation order 0, 120, 40, 80, 200, 160 ms): untouched.
        val reordered = listOf(0L, 120_000L, 40_000L, 80_000L, 200_000L, 160_000L)
        assertEquals(reordered, reordered.map(c::map))
        // A 10 s segment run in order, then the segment clock restarts at 0 (a TS discontinuity):
        // the track continues one frame after its latest time instead of jumping back.
        val d = MediaMux.TrackClock()
        for (i in 0..250) assertEquals(i * 40_000L, d.map(i * 40_000L))
        assertEquals(10_040_000L, d.map(0L))
        assertEquals(10_080_000L, d.map(40_000L))
        // A forward jump of 1 hour (another discontinuity) is folded too.
        assertEquals(10_120_000L, d.map(3_600_080_000L))
        assertEquals(10_160_000L, d.map(3_600_120_000L))
        // A real 5 s gap (a missing segment) is kept as it is.
        assertEquals(15_160_000L, d.map(3_605_120_000L))
    }
}
