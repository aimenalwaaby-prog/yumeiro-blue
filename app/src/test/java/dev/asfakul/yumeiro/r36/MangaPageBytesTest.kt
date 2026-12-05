/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.sources.manga.MangaPageBytes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * r36 A4 (issue #74-6): a page that was already loaded must not be downloaded again when you scroll back, also after the
 * in-memory bitmap cache dropped it. The page bytes are kept on disk (cache folder, size-capped, oldest out first).
 */
class MangaPageBytesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aLoadedPageIsNotDownloadedAgain() = runBlocking {
        val cache = MangaPageBytes(tmp.newFolder("pages"), maxBytes = 1_000_000)
        var downloads = 0
        val fetch = suspend { downloads++; ByteArray(100) { it.toByte() } }
        val a = cache.get("src|https://x/1.jpg|0", fetch)
        val b = cache.get("src|https://x/1.jpg|0", fetch)
        assertEquals(1, downloads)
        assertArrayEquals(a, b)
    }

    @Test fun aNewReaderSessionStillHasThePage() = runBlocking {
        val dir = tmp.newFolder("pages")
        var downloads = 0
        val fetch = suspend { downloads++; ByteArray(50) }
        MangaPageBytes(dir, maxBytes = 1_000_000).get("k", fetch)
        MangaPageBytes(dir, maxBytes = 1_000_000).get("k", fetch)
        assertEquals(1, downloads)
    }

    @Test fun theCacheStaysUnderItsCapOldestOutFirst() = runBlocking {
        val dir = tmp.newFolder("pages")
        val cache = MangaPageBytes(dir, maxBytes = 1_000)
        for (i in 0 until 6) { cache.get("k$i") { ByteArray(300) }; Thread.sleep(15) }
        val total = dir.listFiles()!!.sumOf { it.length() }
        assertTrue("total $total", total <= 1_000)
        var again = 0
        cache.get("k5") { again++; ByteArray(300) }
        assertEquals("the newest page is kept", 0, again)
    }

    @Test fun aFailedDownloadIsNotCached() = runBlocking {
        val cache = MangaPageBytes(tmp.newFolder("pages"), maxBytes = 1_000_000)
        runCatching { cache.get("k") { error("offline") } }
        var downloads = 0
        cache.get("k") { downloads++; ByteArray(10) }
        assertEquals(1, downloads)
    }
}
