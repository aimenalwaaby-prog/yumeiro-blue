/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import android.content.Context
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.verticalScroll
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.components.MTTopBar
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
import org.robolectric.annotation.GraphicsMode

/** r31 corrections item 1: Yumeiro title and mark, no greeting, Top navigation (max 3 right icons). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31cTopNavTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    @Before fun clean() { ctx.getSharedPreferences("yu_top_nav", Context.MODE_PRIVATE).edit().clear().commit(); TopNavPrefs.resetForTest() }
    @After fun restore() { TopNavPrefs.resetForTest() }

    @Test fun a_defaultsAreSearchInboxShowVideos() {
        assertEquals(listOf(Action.SEARCH, Action.INBOX, Action.SHOW_VIDEOS), TopNavPrefs.DEFAULT)
        assertFalse("the AI sparkle is not on every page by default", Action.ASSISTANT in TopNavPrefs.DEFAULT)
        assertEquals("r34 item 34: the owner raised it from 3", 4, TopNavPrefs.MAX)
    }

    @Test fun b_fifthIconIsRefusedAndOrderIsCatalogue() {
        val four = TopNavPrefs.toggled(TopNavPrefs.DEFAULT, Action.ASSISTANT)!!
        assertEquals(listOf(Action.SEARCH, Action.INBOX, Action.ASSISTANT, Action.SHOW_VIDEOS), four)
        assertNull("5th refused", TopNavPrefs.toggled(four, Action.EXTENSIONS))
        val two = TopNavPrefs.toggled(TopNavPrefs.DEFAULT, Action.INBOX)!!
        assertEquals(listOf(Action.SEARCH, Action.SHOW_VIDEOS), two)
        assertEquals(listOf(Action.SEARCH, Action.ASSISTANT, Action.SHOW_VIDEOS), TopNavPrefs.toggled(two, Action.ASSISTANT))
        assertEquals("sanitize caps and orders", listOf(Action.SEARCH, Action.INBOX, Action.ASSISTANT, Action.EXTENSIONS),
            TopNavPrefs.sanitize(listOf(Action.SHOW_VIDEOS, Action.EXTENSIONS, Action.ASSISTANT, Action.INBOX, Action.SEARCH, Action.SEARCH)))
        assertEquals("only what this page offers", listOf(Action.SEARCH), TopNavPrefs.shown(TopNavPrefs.DEFAULT, setOf(Action.SEARCH, Action.EXTENSIONS)))
    }

    @Test fun c_choiceIsSavedAndReloaded() {
        assertTrue(TopNavPrefs.toggle(ctx, Action.SHOW_VIDEOS))
        assertTrue(TopNavPrefs.toggle(ctx, Action.EXTENSIONS))
        assertTrue(TopNavPrefs.toggle(ctx, Action.ASSISTANT))
        assertFalse("5th refused", TopNavPrefs.toggle(ctx, Action.SHOW_VIDEOS))
        val saved = ctx.getSharedPreferences("yu_top_nav", Context.MODE_PRIVATE).getString("actions", null)
        assertEquals("search,inbox,assistant,extensions", saved)
    }

    @Test fun d_barShowsYumeiroMarkNoGreetingAndOnlyPickedIcons() {
        rule.setContent {
            MTPlayerTheme {
                MTTopBar(
                    title = "Yumeiro", overline = null, searchQuery = "", onSearchQueryChange = {},
                    onInboxClick = {}, onTitleClick = {}, titleIsLogo = true, titleTag = "yumix_logo",
                    onSearchClick = {}, onExtensionsClick = {}, onAssistantClick = {},
                    onExtensionsPageClick = {}, topActions = listOf(Action.SEARCH, Action.ASSISTANT, Action.EXTENSIONS),
                )
            }
        }
        rule.waitForIdle()
        assertEquals(1, count("topbar_yumeiro_mark"))
        assertEquals(1, rule.onAllNodesWithText("Yumeiro", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Yumix", useUnmergedTree = true).fetchSemanticsNodes().size)
        for (g in listOf("Good morning", "Good afternoon", "Good evening", "Good night"))
            assertEquals(g, 0, rule.onAllNodesWithText(g, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, count("topbar_search_action"))
        assertEquals(1, count("topbar_assistant_action"))
        assertEquals(1, count("topbar_extensions_action"))
        assertEquals(0, count("topbar_inbox_action"))
        assertEquals(0, count("online_filter"))
    }

    @Test fun e_assistantHiddenUnlessPicked() {
        rule.setContent {
            MTPlayerTheme {
                MTTopBar(title = "Music", searchQuery = "", onSearchQueryChange = {}, onInboxClick = {},
                    onAssistantClick = {}, topActions = TopNavPrefs.DEFAULT)
            }
        }
        rule.waitForIdle()
        assertEquals("AI set up but not picked: no sparkle", 0, count("topbar_assistant_action"))
        assertEquals(1, count("topbar_inbox_action"))
    }

    /** r34 item 34: four icons now (actions and pages together); the fifth is refused. */
    @Test fun f_settingsSectionTogglesAndRefusesTheFifth() {
        rule.setContent { MTPlayerTheme { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            dev.asfakul.yumeiro.ui.screens.settings.TopNavSettingsSection()
        } } }
        rule.waitForIdle()
        assertEquals(1, count("top_nav_settings"))
        for (a in Action.entries) assertEquals(a.id, 1, count("top_nav_switch_${a.id}"))
        rule.onNodeWithTag("top_nav_switch_search", true).assertIsOn()
        rule.onNodeWithTag("top_nav_switch_assistant", true).assertIsOff()
        rule.onNodeWithTag("top_nav_switch_assistant", true).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("top_nav_switch_assistant", true).assertIsOn()
        assertEquals(listOf(Action.SEARCH, Action.INBOX, Action.ASSISTANT, Action.SHOW_VIDEOS), TopNavPrefs.on.value)
        rule.onNodeWithTag("top_nav_page_downloads", true).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("a 5th (a page) is refused", TopNavPrefs.pages.value.isEmpty())
        rule.onNodeWithTag("top_nav_switch_inbox", true).performScrollTo().performClick()
        rule.onNodeWithTag("top_nav_page_downloads", true).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("top_nav_switch_inbox", true).assertIsOff()
        assertEquals(listOf(dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut.DOWNLOADS), TopNavPrefs.pages.value)
    }

    /** Item 15: a tap on the bar link already shown reaches the app (device run 46916157395: it was dropped). */
    @Test fun retapOnTheShownLinkIsReported() {
        val items = dev.asfakul.yumeiro.ui.navigation.bottomNavItems
        val shown = items.first()
        val navigated = mutableListOf<String>(); val reselected = mutableListOf<String>()
        rule.setContent {
            MTPlayerTheme {
                dev.asfakul.yumeiro.ui.components.MTBottomBar(currentRoute = shown.route,
                    onNavigateToRoute = { navigated += it }, onReselect = { reselected += it })
            }
        }
        rule.onNodeWithTag(shown.testTag).performClick()
        rule.waitForIdle()
        assertEquals(listOf(shown.route), reselected)
        assertTrue("a re-tap is not a navigation", navigated.isEmpty())
        rule.onNodeWithTag(items[1].testTag).performClick()
        rule.waitForIdle()
        assertEquals(listOf(items[1].route), navigated)
    }

    /** Items 13 + 15 on TV: the rail lights the page open now and reports OK on it as a re-tap. */
    @Test fun railLightsThePinnedPageAndReportsRetap() {
        val items = dev.asfakul.yumeiro.ui.navigation.bottomNavItems
        val tab = items[0]; val pinned = items[1]
        val navigated = mutableListOf<String>(); val reselected = mutableListOf<String>()
        rule.setContent {
            MTPlayerTheme {
                dev.asfakul.yumeiro.ui.tv.TvNavRail(currentRoute = tab.route, items = items,
                    onNavigate = { navigated += it }, onSettings = {}, onReselect = { reselected += it }, activeRoute = pinned.route)
            }
        }
        rule.onNodeWithTag("tv_${tab.testTag}").performClick()
        rule.waitForIdle()
        assertEquals("the tab under a pinned page opens again", listOf(tab.route), navigated)
        rule.onNodeWithTag("tv_${pinned.testTag}").performClick()
        rule.waitForIdle()
        assertEquals(listOf(pinned.route), reselected)
    }
}
