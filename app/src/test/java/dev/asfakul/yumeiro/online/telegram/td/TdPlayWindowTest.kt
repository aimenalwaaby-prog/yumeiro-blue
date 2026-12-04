/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r34 item 4: a play source keeps a bounded window ahead and asks for the next one only near its end. */
class TdPlayWindowTest {
    private val mb = 1024L * 1024
    private fun file(offset: Long, prefix: Long, active: Boolean = false, done: Boolean = false) = buildJsonObject {
        put("size", 900 * mb)
        putJsonObject("local") {
            put("path", "/x"); put("download_offset", offset); put("downloaded_prefix_size", prefix)
            put("is_downloading_active", active); put("is_downloading_completed", done)
        }
    }

    @Test fun asksForTheNextWindowNearTheEnd() {
        val f = file(offset = 0, prefix = 32 * mb)
        assertNull(TdFileSource.nextWindowAt(f, 10 * mb, 900 * mb, 12 * mb))
        assertEquals(32 * mb, TdFileSource.nextWindowAt(f, 25 * mb, 900 * mb, 12 * mb))
    }

    @Test fun nothingWhileFetchingOrDoneOrOutside() {
        assertNull(TdFileSource.nextWindowAt(file(0, 32 * mb, active = true), 25 * mb, 900 * mb, 12 * mb))
        assertNull(TdFileSource.nextWindowAt(file(0, 900 * mb, done = true), 895 * mb, 900 * mb, 12 * mb))
        assertNull(TdFileSource.nextWindowAt(file(100 * mb, 32 * mb), 25 * mb, 900 * mb, 12 * mb))
        assertNull(TdFileSource.nextWindowAt(file(868 * mb, 32 * mb), 890 * mb, 900 * mb, 12 * mb))
    }

    @Test fun playWindowIsBounded() {
        assertEquals(32 * mb, TdFileSource.PLAY_WINDOW)
    }
}
