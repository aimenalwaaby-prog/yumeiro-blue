/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.ui.screens.music.MusicMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** r31 §6 (group D): one unified Music page, no online/device/mix menu; offline shows the device audio. */
class GroupR31MusicTest {
    private fun src(rel: String) = (java.io.File(rel).takeIf { it.exists() } ?: java.io.File("app/$rel")).readText()

    @Test fun a_onlineTheMusicPageIsTheMixOfflineTheDeviceAudio() {
        assertEquals(MusicMode.ONLINE, MusicMode.defaultFor(online = true)) // r31c item 3
        assertEquals(MusicMode.DEVICE, MusicMode.defaultFor(online = false))
        for (m in MusicMode.entries) assertEquals("offline from $m", MusicMode.DEVICE, MusicMode.follow(m, online = false, picked = m))
        assertEquals(MusicMode.ONLINE, MusicMode.follow(MusicMode.DEVICE, online = true, picked = null))
    }

    @Test fun b_backFromTheDeviceOrOnlineViewReturnsToTheMix() {
        assertEquals(MusicMode.ONLINE, MusicMode.backTo(MusicMode.DEVICE, online = true))
        assertEquals(MusicMode.ONLINE, MusicMode.backTo(MusicMode.MIX, online = true))
        assertNull("online audio itself leaves the page", MusicMode.backTo(MusicMode.ONLINE, online = true))
        assertNull("offline the device audio is the page", MusicMode.backTo(MusicMode.DEVICE, online = false))
    }

    @Test fun c_noSourceMenuOnTheMusicTitle() {
        val app = src("src/main/java/dev/asfakul/yumeiro/ui/screens/MTPlayerApp.kt")
        assertFalse("Music title still opens a source menu", "\"music_source_switch\"" in app)
        assertFalse("the source drop-down is still in the shell", "SourceMenu(" in app)
        val mix = src("src/main/java/dev/asfakul/yumeiro/ui/screens/music/MusicMix.kt")
        org.junit.Assert.assertTrue("the Mix always links the device library and YouTube Music", "item(\"links\")" in mix)
        assertFalse("the tour still points at the source pill", "\"topbar_source_pill\"" in src("src/main/java/dev/asfakul/yumeiro/ui/screens/extras/ExploreTour.kt"))
    }
}
