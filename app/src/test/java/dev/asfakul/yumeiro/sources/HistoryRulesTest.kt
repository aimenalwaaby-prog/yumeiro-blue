/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources

import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r34 item 1: Manga / Novel history delete rules. */
class HistoryRulesTest {
    private val readSaved = MangaLibrary.Entry("p", "a", "A", saved = true, lastChapterUrl = "c1", lastChapterName = "Ch 1", lastPage = 4, lastOffset = .5f, readChapters = listOf("c1"))
    private val readOnly = MangaLibrary.Entry("p", "b", "B", lastChapterUrl = "c9", lastPage = 2)
    private val savedUnread = MangaLibrary.Entry("p", "c", "C", saved = true)

    @Test fun clearAllMangaDropsUnsavedAndResetsSaved() {
        val out = HistoryRules.forgetManga(listOf(readSaved, readOnly, savedUnread), null)
        assertEquals(listOf("a", "c"), out.map { it.url })
        val a = out.first()
        assertNull(a.lastChapterUrl); assertNull(a.lastChapterName); assertEquals(0, a.lastPage); assertEquals(0f, a.lastOffset)
        assertTrue(a.saved); assertEquals(listOf("c1"), a.readChapters)
        assertEquals(savedUnread, out[1])
    }

    @Test fun removeOneMangaTouchesOnlyThatKey() {
        val out = HistoryRules.forgetManga(listOf(readSaved, readOnly), setOf(readOnly.key))
        assertEquals(listOf(readSaved), out)
    }

    @Test fun novelsFollowTheSameRules() {
        val saved = NovelLibrary.Entry("n", "x", "X", null, saved = true, chapterPath = "c", chapterName = "C", chapterIndex = 3, position = .4f, readAt = 10)
        val read = NovelLibrary.Entry("n", "y", "Y", null, chapterPath = "c", readAt = 20)
        val map = linkedMapOf(saved.key to saved, read.key to read)
        val all = HistoryRules.forgetNovels(map, null)
        assertEquals(setOf(saved.key), all.keys)
        val x = all.getValue(saved.key)
        assertTrue(x.saved); assertEquals(0L, x.readAt); assertNull(x.chapterPath); assertEquals(-1, x.chapterIndex)
        val one = HistoryRules.forgetNovels(map, setOf(read.key))
        assertEquals(mapOf(saved.key to saved), one)
    }
}
