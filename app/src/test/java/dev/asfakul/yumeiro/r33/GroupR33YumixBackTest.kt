/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.components.NextFramePages
import dev.asfakul.yumeiro.ui.components.ScrollMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r33 item 29: the rules that bring Yumix back exactly as it was after Stream Details. */
class GroupR33YumixBackTest {
    @Test fun keptListIsReusedOnlyWhenFreeAndRecent() {
        assertTrue(ScrollMemory.reusable(users = 0, at = 1_000, now = 2_000))
        assertFalse("a list still on screen keeps its own state", ScrollMemory.reusable(users = 1, at = 1_000, now = 2_000))
        assertFalse("old spots are dropped", ScrollMemory.reusable(users = 0, at = 0, now = ScrollMemory.TTL_MS + 1))
    }

    @Test fun returningPageShowsItsContentAtOnce() {
        assertTrue(NextFramePages.isReturn(now = 10_500, at = 10_000))
        assertFalse(NextFramePages.isReturn(now = 10_000 + NextFramePages.RETURN_MS + 1, at = 10_000))
        assertFalse("a clock before the return is not a return", NextFramePages.isReturn(now = 9_000, at = 10_000))
    }

    @Test fun collapsedShelvesDoNotMoveTheCardsYouSaw() {
        // Run 47277756711 (api33-lowram): the cards left at 1290 px came back 305 px above the top.
        val left = listOf("discover_services_all" to -305, "ex_onshort" to 1290)
        assertEquals(-1595, ScrollMemory.anchorShift(left, listOf("ex_onshort" to -305, "ex_next" to 600)))
        assertEquals("nothing moved", 0, ScrollMemory.anchorShift(left, listOf("discover_services_all" to -305, "ex_onshort" to 1290)))
        assertNull("no remembered card on screen: leave it", ScrollMemory.anchorShift(left, listOf("other" to 0)))
        assertNull(ScrollMemory.anchorShift(emptyList(), listOf("other" to 0)))
    }
}
