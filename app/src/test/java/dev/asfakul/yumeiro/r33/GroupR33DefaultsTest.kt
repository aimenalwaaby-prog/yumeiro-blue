/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.sources.hub.YumeiroHub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r33 items 34 and 35: background play for video and the Yumeiro extension start OFF on a fresh install. */
@RunWith(RobolectricTestRunner::class)
class GroupR33DefaultsTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun backgroundPlayIsOffOnAFreshInstall() {
        ctx.getSharedPreferences("mt_player", Context.MODE_PRIVATE).edit().clear().commit()
        PlayerSettings::class.java.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(PlayerSettings, false)
        PlayerSettings.init(ctx)
        assertFalse("background play starts off", PlayerSettings.backgroundPlay.value)
    }

    @Test fun yumeiroDefaultRule() {
        assertFalse("fresh install: off", YumeiroHub.defaultFor(hasSavedChoice = false, savedChoice = true, fresh = true))
        assertTrue("update from an older version: stays on", YumeiroHub.defaultFor(hasSavedChoice = false, savedChoice = true, fresh = false))
        assertFalse("update, the user had it off: stays off", YumeiroHub.defaultFor(hasSavedChoice = true, savedChoice = false, fresh = false))
        assertTrue("the user's choice wins", YumeiroHub.defaultFor(hasSavedChoice = true, savedChoice = true, fresh = true))
    }

    @Test fun seedWritesOffForEveryPartOnAFreshInstall() {
        (listOf("yumeiro_catalog") + YumeiroHub.PART_PREFS).forEach { ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
        YumeiroHub.seedDefault(ctx)
        (listOf("yumeiro_catalog") + YumeiroHub.PART_PREFS).forEach {
            val p = ctx.getSharedPreferences(it, Context.MODE_PRIVATE)
            assertTrue("$it has a saved choice", p.contains("enabled"))
            assertEquals("$it is off", false, p.getBoolean("enabled", true))
        }
    }
}
