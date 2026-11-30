/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/** R28 item 50: what Hikari's Telegram plays and Yumeiro's did not (audit: AUDIT_R28_TELEGRAM_VS_HIKARI.md). */
class R28TelegramHikariTest {
    private val size = 1_000_000L

    private fun fileObj(id: Int, path: String, offset: Long, prefix: Long, active: Boolean = true) = tdObject("file") {
        put("id", id); put("size", size); put("expected_size", size)
        put("local", tdObject("localFile") {
            put("path", path); put("is_downloading_active", active); put("is_downloading_completed", false)
            put("download_offset", offset); put("downloaded_prefix_size", prefix); put("can_be_downloaded", true)
        })
    } as JsonObject

    private fun answer(req: JsonObject, o: JsonObject) = JsonObject(o + ("@extra" to req["@extra"]!!))

    private fun disk() = File.createTempFile("tgh", ".bin").apply { writeBytes(ByteArray(size.toInt()) { (it % 251).toByte() }); deleteOnExit() }

    @Test fun bytesOnDiskOutsideTheCurrentDownloadAreReadWithoutMovingIt() {
        val d = disk()
        val td = FakeTd { req ->
            when (req.type()) {
                "getFileDownloadedPrefixSize" -> listOf(answer(req, tdObject("fileDownloadedPrefixSize") { put("size", if (req["offset"]!!.jsonPrimitive.long < 200_000) 200_000 - req["offset"]!!.jsonPrimitive.long else 0) } as JsonObject))
                "downloadFile" -> listOf(answer(req, fileObj(5, d.path, req["offset"]!!.jsonPrimitive.long, 0)))
                else -> emptyList()
            }
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        // TDLib is fetching the moov at the end; the start was fetched before.
        client.remember(fileObj(5, d.path, 990_000, 10_000))
        val src = TdFileSource(client, 5, size, "video/mp4", waitMs = 3_000)
        src.begin(40)
        val buf = ByteArray(4096)
        assertEquals(4096, src.read(40, buf, 0, 4096))
        assertEquals((40 % 251).toByte(), buf[0])
        assertTrue("downloadFile moved TDLib away from the end: ${td.sentTypes()}", td.sent.none { it.type() == "downloadFile" })
    }

    @Test fun anExpiredReferenceIsMendedOnceByReadingThePostAgain() {
        val d = disk()
        var asks = 0
        val td = FakeTd { req ->
            when (req.type()) {
                "downloadFile" -> if (req["file_id"]!!.jsonPrimitive.long == 5L) listOf(FakeTd.error(req, 400, "FILE_REFERENCE_EXPIRED"))
                    else listOf(answer(req, fileObj(6, d.path, 0, size)))
                "getFileDownloadedPrefixSize" -> listOf(answer(req, tdObject("fileDownloadedPrefixSize") { put("size", 0) } as JsonObject))
                else -> emptyList()
            }
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        val src = TdFileSource(client, 5, size, "video/mp4", waitMs = 3_000, refresh = { asks++; fileObj(6, d.path, 0, 0, active = false) })
        src.begin(0)
        assertTrue(src.read(0, ByteArray(1024), 0, 1024) > 0)
        assertEquals(1, asks); assertEquals(6, src.fileId)
    }

    @Test fun theRepairIsTriedOnlyOnce() {
        var asks = 0
        val td = FakeTd { req -> if (req.type() == "downloadFile") listOf(FakeTd.error(req, 400, "FILE_REFERENCE_EXPIRED")) else emptyList() }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        val src = TdFileSource(client, 5, size, "video/mp4", waitMs = 2_000, refresh = { asks++; fileObj(5, "", 0, 0, active = false) })
        src.begin(0)
        val e = runCatching { src.read(0, ByteArray(16), 0, 16) }.exceptionOrNull()
        assertTrue("expected the TDLib error, got $e", e is IOException)
        assertEquals(1, asks)
    }

    private fun msg(id: Long, album: Long, video: Boolean) = buildJsonObject {
        put("@type", "message"); put("id", id); put("chat_id", -100L); put("media_album_id", album)
        put("content", if (video) tdObject("messageVideo") {
            put("video", tdObject("video") { put("file_name", "v$id.mp4"); put("mime_type", "video/mp4"); put("video", fileObj(id.toInt(), "", 0, 0)) })
            put("caption", tdObject("formattedText") { put("text", "") })
        } else tdObject("messageText") { put("text", tdObject("formattedText") { put("text", "Episode") }) })
    }

    @Test fun theVideoAfterALinkedCaptionIsFound() {
        val caption = msg(10, 7, video = false)
        val page = listOf(msg(14, 0, true), msg(12, 7, true), msg(11, 0, true), caption, msg(9, 0, true))
        assertEquals("same album wins", 12L, TgLibrary.nextVideoAfter(caption, page)!!.long("id"))
        val loose = msg(10, 0, video = false)
        assertEquals("else the nearest later video", 11L, TgLibrary.nextVideoAfter(loose, page)!!.long("id"))
        assertNull("never an older message", TgLibrary.nextVideoAfter(loose, listOf(msg(9, 0, true), loose)))
        assertEquals(100, TgLibrary.PAGE_SIZE)
    }
}
