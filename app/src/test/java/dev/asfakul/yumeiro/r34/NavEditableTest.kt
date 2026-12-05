/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r34 item 16: Music, Reading and Library can be moved and taken off the bar; Yumix and Settings stay put. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NavEditableTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val p = NavPrefs.SHORTCUT_PREFIX
    private val yumix = Screen.Videos.route
    private val music = Screen.Music.route
    private val library = Screen.Library.route
    private val reading = p + "reading"
    private val settings = p + "settings"
    private fun routes() = NavPrefs.config.value.routes
    private fun pages() = NavPrefs.tabItems(NavPrefs.config.value).map { it.route }

    @Before fun clean() { NavPrefs.init(ctx); NavPrefs.reset(ctx) }

    @Test fun musicReadingLibraryCanBeTakenOffAndPutBack() {
        assertTrue(NavPrefs.setTab(ctx, music, false))
        assertTrue(NavPrefs.setTab(ctx, reading, false))
        assertEquals(listOf(yumix, library, settings), routes())
        assertEquals("the pager follows the bar", listOf(yumix, library), pages())
        assertEquals(listOf(music, reading), NavPrefs.barHidden(NavPrefs.config.value).map { it.route })
        assertEquals("$music,$reading".split(',').toSet(), ctx.getSharedPreferences("yu_nav", Context.MODE_PRIVATE).getString("hidden", "")!!.split(',').toSet())
        assertTrue(NavPrefs.setTab(ctx, music, true))
        assertEquals(listOf(yumix, library, music, settings), routes())
    }

    @Test fun builtInsMoveAnywhereBetweenYumixAndSettings() {
        assertTrue(NavPrefs.move(ctx, library, 1))
        assertEquals(listOf(yumix, library, music, reading, settings), routes())
        assertEquals(listOf(yumix, library, music), pages())
        assertTrue(NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.LIVE, true))
        assertEquals("custom links sit before Settings", listOf(yumix, library, music, reading, p + "live", settings), routes())
        assertTrue(NavPrefs.move(ctx, p + "live", 1))
        assertEquals(listOf(yumix, p + "live", library, music, reading, settings), routes())
    }

    @Test fun yumixAndSettingsNeverMoveOrHide() {
        assertFalse(NavPrefs.setTab(ctx, yumix, false))
        assertFalse(NavPrefs.setTab(ctx, settings, false))
        assertFalse(NavPrefs.move(ctx, yumix, 2))
        assertFalse(NavPrefs.move(ctx, settings, 1))
        assertFalse("nothing goes before Yumix", NavPrefs.move(ctx, music, 0))
        assertFalse("nothing goes after Settings", NavPrefs.move(ctx, music, 4))
        assertEquals(listOf(yumix, music, reading, library, settings), routes())
    }
}
