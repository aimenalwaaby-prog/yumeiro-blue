package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.ui.screens.library.MyListOrder
import dev.asfakul.yumeiro.ui.screens.library.MyListOrder.Sort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r36 N1 (#74 "make library like AnymeX and Aniyomi"): search, sort both ways and the Downloaded filter of My List. */
class MyListOrderTest {
    private fun b(name: String, added: Long, status: OnlineBookmarks.Status = OnlineBookmarks.Status.WATCHING, newEps: Int = 0, fav: Boolean = false) =
        OnlineBookmarks.Bookmark("api", "u/$name", name, null, emptyMap(), "series", status, added, newEpisodes = newEps, favorite = fav)

    private val all = listOf(
        b("naruto", 1, newEps = 2), b("Bleach", 3), b("one piece", 2, OnlineBookmarks.Status.COMPLETED, newEps = 5, fav = true),
    )
    private fun names(l: List<OnlineBookmarks.Bookmark>) = l.map { it.name }
    private fun run(query: String = "", status: String? = null, dl: Boolean = false, sort: Sort = Sort.ADDED, desc: Boolean = true,
                    watched: Map<String, Long> = emptyMap(), downloaded: Map<String, Int> = emptyMap()) =
        names(MyListOrder.apply(all, query, status, dl, sort, desc, watched, downloaded))

    @Test fun sortsByEachKeyBothWays() {
        assertEquals(listOf("Bleach", "one piece", "naruto"), run())
        assertEquals(listOf("naruto", "one piece", "Bleach"), run(desc = false))
        assertEquals(listOf("Bleach", "naruto", "one piece"), run(sort = Sort.TITLE, desc = false)) // case-insensitive
        assertEquals(listOf("one piece", "naruto", "Bleach"), run(sort = Sort.NEW_EPISODES))
        val w = mapOf("api|u/naruto" to 50L, "api|u/Bleach" to 10L)
        assertEquals(listOf("naruto", "Bleach", "one piece"), run(sort = Sort.WATCHED, watched = w))
    }

    @Test fun searchIsCaseInsensitiveAndCombinesWithStatus() {
        assertEquals(listOf("one piece"), run(query = "  PIECE "))
        assertEquals(listOf("one piece"), run(status = "COMPLETED"))
        assertEquals(listOf("one piece"), run(status = "FAV"))
        assertEquals(emptyList<String>(), run(query = "bleach", status = "COMPLETED"))
    }

    @Test fun downloadedOnlyKeepsTitlesWithDownloads() {
        assertEquals(listOf("naruto"), run(dl = true, downloaded = mapOf("api|u/naruto" to 3, "api|u/Bleach" to 0)))
    }

    @Test fun titleDefaultsAtoZOthersNewestFirst() {
        assertFalse(MyListOrder.defaultDescending(Sort.TITLE))
        assertTrue(MyListOrder.defaultDescending(Sort.ADDED))
        assertTrue(MyListOrder.defaultDescending(Sort.WATCHED))
    }
}
