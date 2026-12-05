/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.online.telegram.td.TdFileSource
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r34 item 29: a Telegram video starts as fast as TMPlayer's. Fail-before: every read asked TDLib for a 32 MB window,
 * so an MP4 with its moov at the end fetched 32 MB of the end before the first frame; MKV documents sent as
 * "application/octet-stream" reached the player without their type.
 */
class TelegramFastStartTest {
    private val mb = 1024L * 1024
    private val len = 1_500 * mb
    private val w = TdFileSource.PLAY_WINDOW

    @Test fun indexAtTheEndIsASmallProbe() {
        val first = TdFileSource.planAt(0, len, w, -1, -1, 0)
        assertEquals(TdFileSource.Plan(w, false), first)
        // The moov at the end: 4 MB, not 32 MB.
        val tail = TdFileSource.planAt(len - 3 * mb, len, w, w, -1, 0)
        assertTrue(tail.probe); assertEquals(3 * mb, tail.limit)
        val mid = TdFileSource.planAt(700 * mb, len, w, w, -1, 0)
        assertEquals(TdFileSource.Plan(TdFileSource.PROBE_BYTES, true), mid)
        // Back at the playhead: the window again.
        assertEquals(TdFileSource.Plan(w, false), TdFileSource.planAt(w, len, w, w, 704 * mb, 1))
    }

    @Test fun readingOnPastProbesIsASeek() {
        val p = TdFileSource.PROBE_BYTES
        assertTrue(TdFileSource.planAt(700 * mb + p, len, w, w, 700 * mb + p, 1).probe)
        assertEquals(TdFileSource.Plan(w, false), TdFileSource.planAt(700 * mb + 2 * p, len, w, w, 700 * mb + 2 * p, TdFileSource.PROMOTE_AFTER))
    }

    @Test fun downloadsStillTakeTheWholeFile() {
        assertEquals(TdFileSource.Plan(0, false), TdFileSource.planAt(len - mb, len, 0, -1, -1, 0))
    }

    @Test fun documentsCarryTheirRealType() {
        assertEquals("video/x-matroska", TgLibrary.playMime("application/octet-stream", "mkv"))
        assertEquals("video/x-matroska", TgLibrary.playMime("", "mkv"))
        assertEquals("video/mp4", TgLibrary.playMime("video/mp4", "mkv"))
        assertEquals("application/octet-stream", TgLibrary.playMime("application/octet-stream", "wma"))
        assertFalse(TgLibrary.playMime("application/zip", "zip").startsWith("video/x-"))
    }
}
