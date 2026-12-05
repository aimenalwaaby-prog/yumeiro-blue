/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources

import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary

/**
 * r34 item 1: pure rules for deleting Manga and Novel reading history (unit tested in HistoryRulesTest).
 * Saved titles stay saved (and keep read marks); unsaved ones only existed because they were read, so they go.
 */
object HistoryRules {
    fun forgetManga(list: List<MangaLibrary.Entry>, keys: Set<String>?): List<MangaLibrary.Entry> = list.mapNotNull { e ->
        val hit = e.lastChapterUrl != null && (keys == null || e.key in keys)
        when {
            !hit -> e
            !e.saved -> null
            else -> e.copy(lastChapterUrl = null, lastChapterName = null, lastPage = 0, lastOffset = 0f)
        }
    }

    fun forgetNovels(map: Map<String, NovelLibrary.Entry>, keys: Set<String>?): Map<String, NovelLibrary.Entry> {
        val out = LinkedHashMap<String, NovelLibrary.Entry>()
        map.forEach { (k, e) ->
            val hit = e.readAt > 0 && (keys == null || k in keys)
            when {
                !hit -> out[k] = e
                !e.saved -> Unit
                else -> out[k] = e.copy(chapterPath = null, chapterName = null, chapterIndex = -1, position = 0f, readAt = 0L)
            }
        }
        return out
    }
}
