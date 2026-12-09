/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.online.telegram.td.TgCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** r44 N9: streamed Telegram video does not stay on the phone after the video or the app is closed. */
class GroupR44TelegramCacheTest {
    @Test fun quietMeansThePlayerLetGo() {
        assertTrue(TgCache.Rules.quiet(lastReadAt = 1_000, now = 9_000, quietMs = 8_000))
        assertFalse("a late read waits for another round, it does not cancel the delete", TgCache.Rules.quiet(5_000, 9_000, 8_000))
    }

    @Test fun startPurgeEmptiesVideoFoldersOfEveryProfileAndKeepsPictures() {
        val root = Files.createTempDirectory("tg").toFile()
        fun put(rel: String, n: Int) = File(root, rel).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(n)) }
        val v1 = put("0/videos/a.mp4", 4000); val v2 = put("2/documents/b.mkv", 3000); val t = put("0/temp/c", 100)
        val pic = put("0/photos/p.jpg", 50); val thumb = put("2/thumbnails/t.jpg", 20)
        assertEquals(7100L, TgCache.purgeVideos(root))
        assertFalse(v1.exists()); assertFalse(v2.exists()); assertFalse(t.exists())
        assertTrue(pic.exists()); assertTrue(thumb.exists())
        assertEquals(0L, TgCache.purgeVideos(root))
        root.deleteRecursively()
    }
}
