/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.ui.navigation.BarMotion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** r28 item 9: bar side and the one-shot arm for a bar page's lateral move. */
class R28BarMotionTest {
    private val bar = listOf("home", "music", "shortcut:settings", "videos", "library", "shortcut:downloads")
    @After fun clear() = BarMotion.clear()

    @Test fun sideFollowsTheBarOrder() {
        assertEquals(1, BarMotion.direction(bar, "home", "shortcut:downloads"))
        assertEquals(-1, BarMotion.direction(bar, "library", "shortcut:settings"))
        assertEquals(0, BarMotion.direction(bar, "videos", "videos"))
        assertEquals(0, BarMotion.direction(bar, null, "videos"))
        assertEquals(0, BarMotion.direction(bar, "online_title", "videos"))
        assertEquals("mirrored in right-to-left", -1, BarMotion.direction(bar, "home", "library", rtl = true))
    }

    @Test fun armedOnlyForItsOwnPairAndOnlyBriefly() {
        BarMotion.arm("home", "downloads", 1, now = 1_000)
        assertEquals(1, BarMotion.lateral("home", "downloads", now = 1_100))
        assertEquals("Back is a normal pop", 0, BarMotion.lateral("downloads", "home", now = 1_100))
        assertEquals("arguments do not matter", 1, BarMotion.lateral("home", "downloads?x={x}", now = 1_200))
        assertEquals("expired", 0, BarMotion.lateral("home", "downloads", now = 1_000 + BarMotion.WINDOW_MS + 1))
        assertEquals("cleared once expired", 0, BarMotion.lateral("home", "downloads", now = 1_100))
        BarMotion.arm("home", "x", 0, now = 2_000)
        assertEquals(0, BarMotion.lateral("home", "x", now = 2_001))
    }

    @Test fun keyDropsArguments() {
        assertEquals("sources", BarMotion.key("sources?tab={tab}"))
        assertEquals("online_title", BarMotion.key("online_title/{api}/{url}"))
        assertEquals("", BarMotion.key(null))
    }
}
