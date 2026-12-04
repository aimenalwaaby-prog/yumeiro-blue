/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.ui.screens.online.WatchEpisodeWindow
import dev.asfakul.yumeiro.ui.screens.online.WatchTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r31 §10 (group H): the tabs under the player and the 12-episode window. */
class GroupR31PlayerTest {
    @Test fun a_tabs_detailsFirst_rateOnlyWhenRateable() {
        assertEquals(listOf("details", "subtitles", "rate"), WatchTab.available(canRate = true).map { it.id })
        assertEquals(listOf(WatchTab.DETAILS, WatchTab.SUBTITLES), WatchTab.available(canRate = false))
    }

    @Test fun b_tabPick_defaultsToDetails() {
        assertEquals(WatchTab.DETAILS, WatchTab.pick(null, true))
        assertEquals(WatchTab.SUBTITLES, WatchTab.pick("subtitles", true))
        assertEquals(WatchTab.RATE, WatchTab.pick("rate", true))
        assertEquals(WatchTab.DETAILS, WatchTab.pick("rate", false))
        assertEquals(WatchTab.DETAILS, WatchTab.pick("gone", true))
    }

    @Test fun c_window_twelveThenTwelveMore_playingAlwaysInside() {
        assertEquals(12, WatchEpisodeWindow.first(0))
        assertEquals(12, WatchEpisodeWindow.first(11))
        assertEquals(24, WatchEpisodeWindow.first(12))
        assertEquals(12, WatchEpisodeWindow.shown(12, 20))
        assertEquals(5, WatchEpisodeWindow.shown(12, 5))
        assertTrue(WatchEpisodeWindow.hasMore(12, 20))
        assertEquals(20, WatchEpisodeWindow.more(12, 20))
        assertEquals(24, WatchEpisodeWindow.more(12, 40))
        assertFalse(WatchEpisodeWindow.hasMore(20, 20))
    }
}
