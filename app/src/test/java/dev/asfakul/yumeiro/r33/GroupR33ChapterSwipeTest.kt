/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.components.ChapterSwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Carried r32 item 22: when a sideways swipe in a reader turns the chapter. */
class GroupR33ChapterSwipeTest {
    private val w = 1_000f

    @Test fun farSwipeTurns() {
        assertEquals(1, ChapterSwipe.decide(-300f, 0f, w, rtl = false))
        assertEquals(-1, ChapterSwipe.decide(300f, 0f, w, rtl = false))
        assertEquals("right to left: a swipe to the right is forward", 1, ChapterSwipe.decide(300f, 0f, w, rtl = true))
    }

    @Test fun shortSwipeOnlyTurnsWhenFlicked() {
        assertEquals(0, ChapterSwipe.decide(-120f, -200f, w, rtl = false))
        assertEquals(1, ChapterSwipe.decide(-120f, -2_000f, w, rtl = false))
        assertEquals("a flick back the other way does not turn", 0, ChapterSwipe.decide(-120f, 2_000f, w, rtl = false))
        assertEquals("a nudge never turns", 0, ChapterSwipe.decide(-40f, -3_000f, w, rtl = false))
    }

    @Test fun onlyClearlySidewaysSwipesCount() {
        assertNull(ChapterSwipe.sideways(3f, 2f, slop = 8f))
        assertEquals(true, ChapterSwipe.sideways(-40f, 10f, slop = 8f))
        assertEquals("diagonal scroll stays with the list", false, ChapterSwipe.sideways(30f, 25f, slop = 8f))
        assertEquals(false, ChapterSwipe.sideways(2f, 40f, slop = 8f))
    }
}
