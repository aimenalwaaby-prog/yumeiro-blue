/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaChapterNav
import dev.asfakul.yumeiro.sources.manga.MangaReaderPrefs
import dev.asfakul.yumeiro.sources.manga.MangaScanlators
import dev.asfakul.yumeiro.sources.tachiyomi.SourceFilterState
import eu.kanade.tachiyomi.source.model.Filter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r44 (message 17, manga): scanlation groups, the source's own filters, auto scroll and page colour. */
class GroupR44MangaTest {
    private val chapters = (3 downTo 1).flatMap { n ->
        listOf(MangaChapter("a$n", "Ch $n A", n.toFloat(), 0, "Alpha"), MangaChapter("b$n", "Ch $n B", n.toFloat(), 0, "Beta"), )
    } + MangaChapter("x", "Extra", 0.5f, 0, null)

    @Test fun groupsAreCountedMostFirstWithUnnamedOnesTogether() {
        assertEquals(listOf("Alpha" to 3, "Beta" to 3, MangaScanlators.NONE to 1), MangaScanlators.groups(chapters))
    }

    @Test fun hiddenGroupsLeaveTheListButTheOpenChapterStays() {
        assertEquals(chapters, MangaScanlators.filter(chapters, emptySet()))
        assertEquals(listOf("a3", "a2", "a1", "x"), MangaScanlators.filter(chapters, setOf("Beta")).map { it.url })
        assertEquals(listOf("a3", "b3", "a2", "a1", "x"), MangaScanlators.filter(chapters, setOf("Beta"), keepUrl = "b3").map { it.url })
        assertEquals(listOf("a3", "b3", "a2", "b2", "a1", "b1"), MangaScanlators.filter(chapters, setOf(MangaScanlators.NONE)).map { it.url })
    }

    @Test fun theNextChapterStaysInTheChosenGroup() {
        // Both groups: numbers repeat, so the source order decides and Next from Alpha 1 lands on Beta's copy.
        assertEquals("b2", MangaChapterNav.neighbours(chapters.dropLast(1), "a1").second?.url)
        val alpha = MangaScanlators.filter(chapters.dropLast(1), setOf("Beta"), keepUrl = "a1")
        assertEquals(null to "a2", MangaChapterNav.neighbours(alpha, "a1").let { it.first?.url to it.second?.url })
    }

    private class S : Filter.Select<String>("Status", arrayOf("Any", "Ongoing", "Done"))
    private class T(name: String) : Filter.TriState(name)
    private class C : Filter.CheckBox("Free")
    private class X : Filter.Text("Author")
    private class O : Filter.Sort("Order", arrayOf("Popular", "New"), Selection(0, false))
    private class G : Filter.Group<T>("Genres", listOf(T("Action"), T("Romance")))
    private fun list() = listOf(Filter.Header("h"), S(), C(), X(), O(), G())

    @Test fun filterStatesCarryOverOntoAFreshListAndAreCounted() {
        val edited = list()
        (edited[1] as S).state = 2; (edited[2] as C).state = true; (edited[3] as X).state = "Oda"
        (edited[4] as O).state = Filter.Sort.Selection(1, true); (edited[5] as G).state[1].state = Filter.TriState.STATE_EXCLUDE
        assertEquals(5, SourceFilterState.changed(list(), edited))
        assertEquals(0, SourceFilterState.changed(list(), list()))
        val fresh = list()
        SourceFilterState.copy(edited, fresh)
        assertEquals(2, (fresh[1] as S).state)
        assertEquals(true, (fresh[2] as C).state)
        assertEquals("Oda", (fresh[3] as X).state)
        assertEquals(Filter.Sort.Selection(1, true), (fresh[4] as O).state)
        assertEquals(Filter.TriState.STATE_EXCLUDE, (fresh[5] as G).state[1].state)
        assertEquals(Filter.TriState.STATE_IGNORE, (fresh[5] as G).state[0].state)
    }

    @Test fun aChangedListShapeIsNotCopiedOntoTheWrongFilter() {
        val edited = list(); (edited[1] as S).state = 2
        val other = listOf(Filter.Header("h"), C(), S())
        SourceFilterState.copy(edited, other)
        assertEquals(false, (other[1] as C).state)
        assertEquals(0, (other[2] as S).state)
    }

    @Test fun autoScrollSpeedAndPageTimer() {
        assertEquals(20f, MangaReaderPrefs.autoDpPerSecond(1), 0f)
        assertEquals(200f, MangaReaderPrefs.autoDpPerSecond(10), 0f)
        assertEquals(200f, MangaReaderPrefs.autoDpPerSecond(99), 0f)
        assertEquals(12_000L, MangaReaderPrefs.autoPageMillis(1))
        assertEquals(3_000L, MangaReaderPrefs.autoPageMillis(10))
        assertEquals(3, MangaReaderPrefs.Settings().autoSpeed)
    }

    @Test fun pageColourMatrix() {
        assertNull(MangaReaderPrefs.colorMatrix(grayscale = false, invert = false))
        val inv = MangaReaderPrefs.colorMatrix(grayscale = false, invert = true)!!
        assertArrayEquals(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f), inv, 0f)
        val g = MangaReaderPrefs.colorMatrix(grayscale = true, invert = false)!!
        // Every colour row is the same luma weights; alpha untouched.
        for (r in 0 until 3) assertArrayEquals(floatArrayOf(0.2126f, 0.7152f, 0.0722f, 0f, 0f), g.copyOfRange(r * 5, r * 5 + 5), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), g.copyOfRange(15, 20), 0f)
    }
}
