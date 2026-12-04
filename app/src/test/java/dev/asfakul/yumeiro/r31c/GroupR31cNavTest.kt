/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.navigation.TabIsolation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r31 corrections items 13 (pinned links never leak into Yumix / Music) and 15 (re-tap Yumix → top). */
class GroupR31cNavTest {
    private val p = NavPrefs.SHORTCUT_PREFIX
    private val base = listOf(Screen.Videos.route, Screen.Music.route)

    @Test fun a_pinnedVideoLinksGiveYumixBack() {
        assertEquals("online", TabIsolation.yumixSource("youtube", base + (p + NavPrefs.Shortcut.YOUTUBE.id)))
        assertEquals("online", TabIsolation.yumixSource("device", base + (p + NavPrefs.Shortcut.DEVICE_VIDEOS.id)))
        assertEquals("online", TabIsolation.yumixSource("live", base + (p + NavPrefs.Shortcut.LIVE.id)))
        assertNull("unpinned YouTube keeps the dynamic slot", TabIsolation.yumixSource("youtube", base))
        assertNull("already Yumix", TabIsolation.yumixSource("online", base + (p + NavPrefs.Shortcut.YOUTUBE.id)))
    }

    @Test fun b_pinnedMusicLinksGiveMusicBack() {
        assertEquals("mix", TabIsolation.musicMode("device", base + (p + NavPrefs.Shortcut.AUDIO.id), "mix"))
        assertEquals("mix", TabIsolation.musicMode("online", base + (p + NavPrefs.Shortcut.YTMUSIC.id), "mix"))
        assertNull("unpinned Audio stays", TabIsolation.musicMode("device", base, "mix"))
        assertNull("the tab's own mode stays", TabIsolation.musicMode("mix", base + (p + NavPrefs.Shortcut.MIX.id), "mix"))
    }

    @Test fun c_retapOnlyOnTheYumixFeed() {
        assertTrue(TabIsolation.isRetap(Screen.Home.route, Screen.Videos.route, "online", false))
        assertFalse("sub-page open", TabIsolation.isRetap(Screen.Home.route, Screen.Videos.route, "online", true))
        assertFalse("YouTube in the slot", TabIsolation.isRetap(Screen.Home.route, Screen.Videos.route, "youtube", false))
        assertFalse("other tab", TabIsolation.isRetap(Screen.Home.route, Screen.Music.route, "online", false))
    }
}
