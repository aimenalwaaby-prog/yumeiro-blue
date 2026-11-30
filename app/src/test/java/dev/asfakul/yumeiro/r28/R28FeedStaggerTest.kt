/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.ui.components.Entrance
import org.junit.Assert.assertEquals
import org.junit.Test

/** R28 item 49: where a card comes from, by where it sits (left / middle / right third). */
class R28FeedStaggerTest {
    @Test fun sideByThirds() {
        assertEquals(-1, Entrance.side(100f, 1080f))
        assertEquals(0, Entrance.side(540f, 1080f))
        assertEquals(1, Entrance.side(980f, 1080f))
        assertEquals(0, Entrance.side(360f, 1080f)) // exactly a third: middle
        assertEquals(0, Entrance.side(50f, 0f))      // unknown width: rise
    }
}
