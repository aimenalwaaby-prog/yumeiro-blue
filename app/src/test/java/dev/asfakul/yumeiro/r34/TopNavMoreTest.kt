/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.components.MTTopBar
import dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut
import dev.asfakul.yumeiro.ui.navigation.TopNavPrefs
import dev.asfakul.yumeiro.ui.navigation.TopNavPrefs.Action
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r34 item 34: top navigation is customised like the bottom bar: besides its actions it can hold any page the bottom
 * bar can pin (Downloads, History, Sports…), up to 4 icons in all (was 3 actions only).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TopNavMoreTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun clean() { ctx.getSharedPreferences("yu_top_nav", Context.MODE_PRIVATE).edit().clear().commit(); TopNavPrefs.resetForTest() }
    @After fun restore() { TopNavPrefs.resetForTest() }

    @Test fun a_theTopBarHoldsFourIcons() {
        assertEquals(4, TopNavPrefs.MAX)
        assertEquals(listOf(Action.SEARCH, Action.INBOX, Action.ASSISTANT, Action.SHOW_VIDEOS), TopNavPrefs.toggled(TopNavPrefs.DEFAULT, Action.ASSISTANT))
    }

    @Test fun b_pagesFromTheBottomBarCanBeAddedAndCountTowardsFour() {
        val offered = TopNavPrefs.offeredPages()
        assertTrue("Downloads, History and Sports offered: $offered", offered.containsAll(listOf(Shortcut.DOWNLOADS, Shortcut.HISTORY, Shortcut.SPORTS)))
        assertFalse("Inbox / Extensions / AI are actions already", offered.any { it in setOf(Shortcut.INBOX, Shortcut.EXTENSIONS, Shortcut.ASSISTANT) })
        assertTrue(TopNavPrefs.togglePage(ctx, Shortcut.DOWNLOADS))
        assertEquals(listOf(Shortcut.DOWNLOADS), TopNavPrefs.pages.value)
        assertFalse("a 5th icon is refused", TopNavPrefs.togglePage(ctx, Shortcut.HISTORY))
        assertFalse("an action cannot be added past four either", TopNavPrefs.toggle(ctx, Action.ASSISTANT))
        assertTrue(TopNavPrefs.toggle(ctx, Action.INBOX)) // off: room for one more
        assertTrue(TopNavPrefs.togglePage(ctx, Shortcut.HISTORY))
        assertEquals(listOf(Shortcut.DOWNLOADS, Shortcut.HISTORY), TopNavPrefs.pages.value)
        assertNull("never twice", TopNavPrefs.toggledPage(TopNavPrefs.on.value, TopNavPrefs.pages.value, Shortcut.INBOX))
    }

    @Test fun c_pagesAreSavedAndReloaded() {
        TopNavPrefs.toggle(ctx, Action.SHOW_VIDEOS)
        TopNavPrefs.togglePage(ctx, Shortcut.SPORTS)
        TopNavPrefs.togglePage(ctx, Shortcut.DOWNLOADS)
        assertEquals("search,inbox,page:sports,page:downloads", ctx.getSharedPreferences("yu_top_nav", Context.MODE_PRIVATE).getString("actions", null))
        TopNavPrefs.resetForTest(emptyList()); val f = TopNavPrefs::class.java.getDeclaredField("loaded"); f.isAccessible = true; f.setBoolean(TopNavPrefs, false)
        TopNavPrefs.init(ctx)
        assertEquals(listOf(Action.SEARCH, Action.INBOX), TopNavPrefs.on.value)
        assertEquals(listOf(Shortcut.SPORTS, Shortcut.DOWNLOADS), TopNavPrefs.pages.value)
    }

    @Test fun d_theBarShowsAPickedPageAndOpensIt() {
        var opened: Shortcut? = null
        rule.setContent {
            MTPlayerTheme {
                MTTopBar(
                    title = "Library", searchQuery = "", onSearchQueryChange = {}, onInboxClick = {},
                    topActions = listOf(Action.SEARCH, Action.INBOX), topPages = listOf(Shortcut.DOWNLOADS, Shortcut.HISTORY),
                    onTopPageClick = { opened = it },
                )
            }
        }
        assertEquals(1, rule.onAllNodesWithTag("topbar_page_downloads", true).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithTag("topbar_page_history", true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("topbar_page_history", true).performClick()
        assertEquals(Shortcut.HISTORY, opened)
    }
}
