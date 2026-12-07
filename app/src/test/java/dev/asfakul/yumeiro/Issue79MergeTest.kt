/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaOfflineBook
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #79: the pure parts (which download plays, kept pages filling an empty answer). */
class Issue79MergeTest {
    private fun item(data: String?, status: OnlineDownloads.Status = OnlineDownloads.Status.DONE, hidden: Boolean = false) = OnlineDownloads.Item(
        id = "i$data$status$hidden", title = "T", api = "A", titleUrl = "u", episodeLabel = null, posterUrl = null, posterHeaders = emptyMap(),
        url = "", isHls = false, headers = emptyMap(), fileName = "f.mp4", status = status, kind = OnlineDownloads.Kind.EPISODE, data = data, hidden = hidden,
    )

    @Test fun savedEpisodeIsTheFinishedVisibleMatch() {
        val list = listOf(item("e1", OnlineDownloads.Status.RUNNING), item("e2", hidden = true), item("e3"))
        assertNull(OnlineDownloads.savedEpisodeOf(list, "A", "u", "e1"))
        assertNull(OnlineDownloads.savedEpisodeOf(list, "A", "u", "e2"))
        assertEquals("e3", OnlineDownloads.savedEpisodeOf(list, "A", "u", "e3")?.data)
        assertNull(OnlineDownloads.savedEpisodeOf(list, "B", "u", "e3"))
        assertNull(OnlineDownloads.savedEpisodeOf(list, "A", "other", "e3"))
    }

    @Test fun mangaEmptyAnswerKeepsThePage() {
        val kept = MangaDetails("p", "u", "Title", "c", "Au", "Desc", listOf("Action"), "Ongoing")
        val m = MangaOfflineBook.merge(MangaDetails("p", "u", "", null), kept)
        assertEquals(kept, m)
        val fresh = MangaOfflineBook.merge(MangaDetails("p", "u", "New", null, null, "New desc"), kept)
        assertEquals("New desc", fresh.description); assertEquals("New", fresh.title); assertEquals("c", fresh.cover)
        assertFalse(MangaOfflineBook.complete(MangaOfflineBook.Book(kept, emptyList())))
        assertFalse(MangaOfflineBook.complete(MangaOfflineBook.Book(kept.copy(description = " "), listOf(MangaChapter("c1", "1")))))
        assertTrue(MangaOfflineBook.complete(MangaOfflineBook.Book(kept, listOf(MangaChapter("c1", "1")))))
    }

    @Test fun novelEmptyAnswerKeepsThePage() {
        val ch = listOf(NovelChapter("1", "/1", 1.0, null))
        val kept = NovelDetails("p", "/n", "Name", "c", "Au", "Ongoing", "Sum", listOf("F"), ch)
        assertEquals(kept, NovelOffline.merge(NovelDetails("p", "/n", "", null, null, null, null, emptyList(), emptyList()), kept))
    }
}
