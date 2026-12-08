/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * r31 §11 (group I): streamed Telegram videos are cleaned up. Before r31 nothing deleted them, so app data grew
 * with every video watched (owner report).
 */
@RunWith(RobolectricTestRunner::class)
class GroupR31TelegramCacheTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun a_rules_playKeepsOnlyTheNewVideoAndWhatIsInUse() {
        assertEquals(listOf(1, 2), TgCache.Rules.evictOnPlay(listOf(1, 2, 3), playing = 3, inUse = emptySet()))
        assertEquals(listOf(1), TgCache.Rules.evictOnPlay(listOf(1, 2, 3), playing = 3, inUse = setOf(2)))
        assertEquals(emptyList<Int>(), TgCache.Rules.evictOnPlay(emptyList(), playing = 9, inUse = emptySet()))
    }

    @Test fun b_rules_sweepKeepsNothingStreamed() {
        // r44 N9 (owner): nothing streamed stays after the video or the app is closed; only what is in use stays.
        assertEquals(listOf(1, 2, 3), TgCache.Rules.evictOnSweep(listOf(1, 2, 3), emptySet()))
        assertEquals(listOf(2, 3), TgCache.Rules.evictOnSweep(listOf(1, 2, 3), setOf(1)))
        assertEquals(listOf(4, 5, 1), TgCache.Rules.track(listOf(1, 4, 5), 1))
        assertEquals(listOf(3, 4), TgCache.Rules.track(listOf(1, 2, 3), 4, max = 2))
        assertEquals(listOf(7, 8), TgCache.Rules.parse("7, 8,x,,-1"))
        assertEquals("1.5 GB", TgCache.Rules.label(1536L * 1024 * 1024))
        assertEquals("340 MB", TgCache.Rules.label(340L * 1024 * 1024))
    }

    private fun fakeClient(deleted: MutableList<Int>): Pair<FakeTd, TdClient> {
        val td = FakeTd { req ->
            if (req.type() == "deleteFile") deleted += req.int("file_id")
            listOf(FakeTd.ok(req))
        }
        return td to TdHub(td, pollSeconds = 0.05).newClient()
    }

    @Test fun c_playingANewVideoDeletesThePreviousOneThroughTdlib() = runBlocking {
        val deleted = mutableListOf<Int>()
        val (_, client) = fakeClient(deleted)
        TgCache.claim(ctx, client, 11, emptySet())
        TgCache.claim(ctx, client, 12, emptySet())
        TgCache.claim(ctx, client, 13, inUse = setOf(12)) // 12 is being saved by the downloader: kept
        assertTrue("11 deleted when 12 started", 11 in deleted)
        assertTrue("12 kept while it downloads", 12 !in deleted)
        TgCache.claim(ctx, client, 14, emptySet())
        assertTrue("12 deleted once nothing uses it", 12 in deleted)
        assertTrue("13 deleted when 14 started", 13 in deleted)
        assertTrue("the playing video is never deleted", 14 !in deleted)
    }

    @Test fun d_sweepTrimsPicturesAndDeletesEveryUnusedVideo() = runBlocking {
        val deleted = mutableListOf<Int>()
        val (td, client) = fakeClient(deleted)
        TgCache.track(ctx, 21)
        TgCache.claim(ctx, client, 22, inUse = setOf(21))
        deleted.clear()
        TgCache.sweep(ctx, client, emptySet())
        // r44 N9 (owner: Telegram videos kept taking storage): the sweep no longer keeps the last played video.
        assertEquals("the download copy and the last video both go", listOf(21, 22), deleted.distinct().sorted())
        val trim = td.sent.last { it.type() == "optimizeStorage" }
        assertEquals(TgCache.PICTURE_CEILING_BYTES, trim.long("size"))
        val types = trim["file_types"].toString()
        assertTrue("pictures only, never videos: $types", "fileTypeThumbnail" in types && "\"fileTypeVideo\"" !in types && "fileTypeDocument" !in types)
    }

    @Test fun e_clearWithoutTelegramRunningEmptiesTheFolderAndReportsTheSize() = runBlocking {
        val dir = TgCache.filesDir(ctx).apply { mkdirs() }
        File(dir, "videos").mkdirs()
        File(dir, "videos/a.mp4").writeBytes(ByteArray(4096))
        File(dir, "thumbnails").mkdirs()
        File(dir, "thumbnails/t.jpg").writeBytes(ByteArray(1024))
        assertEquals(5120L, TgCache.sizeBytes(ctx))
        val freed = TgCache.clear(ctx, client = null, inUse = emptySet())
        assertEquals(5120L, freed)
        assertEquals(0L, TgCache.sizeBytes(ctx))
    }
}
