/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LibraryCategories.ALL
import dev.asfakul.yumeiro.library.LibraryCategories.Data
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r44 issue #85: every category can be removed, All and the six defaults too; removed ones come back. */
class GroupR44CategoriesTest {
    private val label = { c: LibraryCategories.Category -> c.name ?: c.id }

    @Test fun allAndDefaultsCanBeRemovedAndComeBack() {
        val d = Data().add("m:1", "fav").removeTab(ALL).removeTab("fav")
        assertFalse(d.showAll)
        assertFalse(d.visible.any { it.id == "fav" })
        assertEquals("the title keeps its category", setOf("fav"), d.of("m:1"))
        assertEquals("six defaults stay in the file", 6, d.categories.size)
        val back = d.restoreRemoved()
        assertTrue(back.showAll && back.visible.size == 6)
        assertEquals(setOf("fav"), back.of("m:1"))
    }

    @Test fun aCustomCategoryIsDeleted() {
        val (d, c) = Data().create("Rewatch", label)
        val after = d.add("m:1", c!!.id).removeTab(c.id)
        assertFalse(after.categories.any { it.id == c.id })
        assertTrue(after.of("m:1").isEmpty())
        assertTrue("a deleted one is not hidden", after.hidden.isEmpty())
    }

    @Test fun theLastTabStays() {
        var d = Data()
        (listOf(ALL) + LibraryCategories.Builtin.entries.map { it.id }).forEach { d = d.removeTab(it) }
        assertEquals("one tab is always left", 1, d.visible.size + if (d.showAll) 1 else 0)
        assertFalse(d.canRemove(d.visible.first().id))
    }

    @Test fun theOpenTabFallsBack() {
        val d = Data().removeTab("watching")
        assertNull("a removed tab shows All", d.tabFor("watching"))
        val noAll = d.removeTab(ALL)
        assertEquals("no All: the first shown one", "fav", noAll.tabFor(null))
        assertEquals("completed", noAll.tabFor("completed"))
    }

    @Test fun arrowsMoveAmongShownOnes() {
        val d = Data().removeTab("watching") // fav, [watching], completed, ...
        val moved = d.move("completed", -1)
        assertEquals(listOf("completed", "fav"), moved.visible.take(2).map { it.id })
    }

    @Test fun savedAndRead() {
        val d = Data().removeTab(ALL).removeTab("dropped")
        val back = LibraryCategories.decode(LibraryCategories.encode(d))
        assertEquals(setOf(ALL, "dropped"), back.hidden)
        assertEquals("old files: nothing removed", emptySet<String>(), LibraryCategories.decode("""{"v":1,"cats":[]}""").hidden)
        val broken = LibraryCategories.decode("""{"v":1,"cats":[],"hidden":["all","fav","watching","completed","on_hold","planning","dropped","x"]}""")
        assertTrue("a file hiding everything shows All again", broken.showAll)
        assertFalse(broken.hidden.contains("x"))
    }
}
