/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * R28-05: Telegram default player stuck on "Reading video details…". TDLib fetches one place of a file at a time.
 * An abandoned connection (the player seeked to the moov box at the end and closed the first one) kept calling
 * downloadFile for its old place every 400 ms, so the download cursor flip-flopped and the new connection starved.
 */
class R28TdSteeringTest {
    private val size = 1_000_000L

    private fun fileObj(path: String, offset: Long, prefix: Long, active: Boolean = true) = tdObject("file") {
        put("id", 5); put("size", size); put("expected_size", size)
        put("local", tdObject("localFile") {
            put("path", path); put("is_downloading_active", active); put("is_downloading_completed", false)
            put("download_offset", offset); put("downloaded_prefix_size", prefix)
        })
    } as JsonObject

    @Test fun abandonedConnectionNeverMovesTheCursorAndTheNewestGetsItsBytes() {
        val disk = File.createTempFile("tgsteer", ".bin").apply { writeBytes(ByteArray(size.toInt()) { (it % 251).toByte() }); deleteOnExit() }
        val asked = CopyOnWriteArrayList<Long>()
        lateinit var td: FakeTd
        td = FakeTd { req ->
            if (req.type() == "downloadFile") {
                val off = req["offset"]!!.jsonPrimitive.long
                asked += off
                // TDLib moves its cursor; bytes there arrive a little later as an updateFile.
                val now = fileObj(disk.path, off, 0)
                thread { Thread.sleep(150); td.push(1, tdObject("updateFile") { put("file", fileObj(disk.path, off, 64 * 1024)) } as JsonObject) }
                listOf(JsonObject(now + ("@extra" to req["@extra"]!!)))
            } else if (req.type() == "getFileDownloadedPrefixSize") {
                // Nothing at 500 000 is on disk yet; the tail arrives through updateFile.
                listOf(tdObject("fileDownloadedPrefixSize") { put("size", 0); put("@extra", req["@extra"]!!) } as JsonObject)
            } else emptyList()
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        val src = TdFileSource(client, 5, size, "video/mp4", waitMs = 6_000)
        val buf = ByteArray(4096)
        var oldError: Throwable? = null
        val old = thread {
            src.begin(0)
            // The first connection wants bytes far from where the newer one will be: it waits there.
            // Like a server thread: keeps reading forward until its socket write fails or the source gives up.
            var pos = 500_000L
            try { while (pos < size) { val n = src.read(pos, buf.copyOf(), 0, 4096); if (n < 0) break; pos += n } } catch (e: IOException) { oldError = e }
        }
        Thread.sleep(80)
        val tail = size - 8_192
        val got = thread { src.begin(tail); assertTrue(src.read(tail, ByteArray(4096), 0, 4096) > 0) }
        got.join(5_000); old.join(5_000)
        assertTrue("old connection should give up quietly", oldError != null)
        val afterTail = asked.dropWhile { it != tail }.drop(1)
        assertTrue("an abandoned reader moved TDLib back: $asked", afterTail.none { it == 500_000L })
    }

    @Test fun downloadFileAnswerWinsOverAnOlderLongerPrefix() {
        val td = FakeTd { emptyList() }
        val c = TdHub(td, pollSeconds = 0.02).newClient()
        c.remember(fileObj("/x", 0, 800_000))
        c.remember(fileObj("/x", 990_000, 0))
        assertEquals("a plain answer never hides more bytes", 0L, c.file(5)!!.obj("local")!!.long("download_offset"))
        c.remember(fileObj("/x", 990_000, 0), authoritative = true)
        assertEquals(990_000L, c.file(5)!!.obj("local")!!.long("download_offset"))
    }
}
