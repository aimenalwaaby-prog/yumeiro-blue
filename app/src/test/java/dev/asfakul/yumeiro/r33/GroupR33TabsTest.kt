/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.components.TabSwipe
import org.junit.Assert.assertEquals
import org.junit.Test

/** r33 item 28: the swipe-to-switch-tabs decision. */
class GroupR33TabsTest {
    private val w = 1000f

    @Test fun swipeLeftGoesToNextTab() = assertEquals(2, TabSwipe.target(1, 4, -300f, 10f, 0f, w, rtl = false))
    @Test fun swipeRightGoesToPreviousTab() = assertEquals(0, TabSwipe.target(1, 4, 300f, 10f, 0f, w, rtl = false))
    @Test fun shortDragStays() = assertEquals(1, TabSwipe.target(1, 4, -120f, 0f, 200f, w, rtl = false))
    @Test fun quickFlickTurns() = assertEquals(2, TabSwipe.target(1, 4, -120f, 0f, -2000f, w, rtl = false))
    @Test fun mostlyVerticalStays() = assertEquals(1, TabSwipe.target(1, 4, -300f, 260f, -2000f, w, rtl = false))
    @Test fun edgesClamp() {
        assertEquals(0, TabSwipe.target(0, 4, 400f, 0f, 0f, w, rtl = false))
        assertEquals(3, TabSwipe.target(3, 4, -400f, 0f, 0f, w, rtl = false))
    }
    @Test fun rightToLeftMirrors() = assertEquals(2, TabSwipe.target(1, 4, 300f, 0f, 0f, w, rtl = true))
    @Test fun singleTabNeverMoves() = assertEquals(0, TabSwipe.target(0, 1, -900f, 0f, 0f, w, rtl = false))
}
