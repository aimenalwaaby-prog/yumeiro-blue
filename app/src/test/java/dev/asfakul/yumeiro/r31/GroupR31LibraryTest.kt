/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.icons.HugeIcons
import dev.asfakul.yumeiro.ui.screens.library.LibraryShelves
import dev.asfakul.yumeiro.ui.screens.library.ReadingTab
import dev.asfakul.yumeiro.ui.screens.stream.LiveLogo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r31 §8 (group F): the Library shelves, the Reading tabs and the Live TV logos and icons. */
@RunWith(RobolectricTestRunner::class)
class GroupR31LibraryTest {
    private fun bm(name: String, at: Long, status: OnlineBookmarks.Status = OnlineBookmarks.Status.PLAN, fav: Boolean = false) =
        OnlineBookmarks.Bookmark("api", "u/$name", name, null, emptyMap(), null, status, at, favorite = fav)

    @Test fun a_myListShelf_listedOrFavourite_newestFirst_capped() {
        val list = listOf(bm("old", 1), bm("gone", 9, OnlineBookmarks.Status.NONE), bm("fav", 5, OnlineBookmarks.Status.NONE, fav = true), bm("new", 7))
        assertEquals(listOf("new", "fav", "old"), LibraryShelves.myList(list).map { it.name })
        assertEquals(LibraryShelves.MAX, LibraryShelves.myList((1..30).map { bm("t$it", it.toLong()) }).size)
    }

    @Test fun b_readingShelf_savedMangaAndNovels_lastTouchedFirst() {
        val manga = listOf(
            MangaLibrary.Entry("p", "m1", "Manga one", saved = true, updatedAt = 10),
            MangaLibrary.Entry("p", "m2", "Not saved", saved = false, lastChapterUrl = "c", updatedAt = 99),
        )
        val novels = listOf(
            NovelLibrary.Entry("n", "n1", "Novel read", null, saved = true, readAt = 20, addedAt = 1),
            NovelLibrary.Entry("n", "n2", "Novel added", null, saved = true, addedAt = 5),
        )
        val books = LibraryShelves.reading(manga, novels)
        assertEquals(listOf("Novel read", "Manga one", "Novel added"), books.map { it.title })
        assertEquals(listOf(LibraryShelves.Kind.NOVEL, LibraryShelves.Kind.MANGA, LibraryShelves.Kind.NOVEL), books.map { it.kind })
        assertEquals(3, LibraryShelves.readingCount(manga, novels))
        assertEquals("keys are unique across kinds", books.size, books.map { it.key }.toSet().size)
    }

    @Test fun c_readingTabs_mangaThenNovels_pickKept() {
        assertEquals(listOf(ReadingTab.MANGA, ReadingTab.NOVELS), ReadingTab.entries.toList())
        assertEquals(ReadingTab.MANGA, ReadingTab.from(null))
        assertEquals(ReadingTab.MANGA, ReadingTab.from("junk"))
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        ReadingTab.save(c, ReadingTab.NOVELS)
        assertEquals(ReadingTab.NOVELS, ReadingTab.load(c))
        ReadingTab.save(c, ReadingTab.MANGA)
    }

    @Test fun d_liveLogo_monogramOnlyWithoutALoadedLogo() {
        assertEquals("BN", LiveLogo.monogram("BBC News"))
        assertEquals("CN", LiveLogo.monogram("CNN"))
        assertEquals("S2", LiveLogo.monogram("Sky-24 HD"))
        assertEquals("TV", LiveLogo.monogram("  "))
        assertTrue(LiveLogo.showMonogram(null, loaded = false))
        assertTrue(LiveLogo.showMonogram("https://x/logo.png", loaded = false))
        assertFalse("a loaded logo is never covered by letters", LiveLogo.showMonogram("https://x/logo.png", loaded = true))
    }

    @Test fun e_liveTools_useHugeIcons() {
        assertSame(HugeIcons.Link01, LiveLogo.toolIcon("live_tool_link"))
        assertSame(HugeIcons.Football, LiveLogo.toolIcon("live_tool_sports"))
        assertNull("group O: brands use their real mark from ToolLooks, not an outline", LiveLogo.toolIcon("stream_telegram"))
        assertSame(HugeIcons.Store01, LiveLogo.toolIcon("market_entry"))
        assertSame("group O: Update all joins the same icon family", HugeIcons.Refresh, LiveLogo.toolIcon("live_tool_sync"))
    }
}
