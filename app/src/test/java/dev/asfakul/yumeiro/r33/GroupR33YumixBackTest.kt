/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.components.NextFramePages
import dev.asfakul.yumeiro.ui.components.ScrollMemory
import org.junit.Assert.assertFalse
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
}
