/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import org.robolectric.annotation.Config

/** EXT-SEC-1 / r44 N4: one extension picked on Yumix shows all its own sections as shelves while scrolling. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1800dp")
class ExtensionSectionsTest {
    @get:Rule val rule = createComposeRule()
    private fun items(p: String, n: Int) = (1..n).map { OnlineItem("$p $it", "https://site.example/$p/$it", "Site", null) }
    private val rows = listOf(
        OnlineRow("Site", "Trending", items("Trend", 30), pageName = "Trending", pageData = "/trending", hasNext = true),
        OnlineRow("Site", "New dramas", items("Drama", 8)), // no paging: See all shows it as one section here
        OnlineRow("Site", "Anime", items("Anime", 12), pageName = "Anime", pageData = "/anime", hasNext = true),
    )
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    private fun show(opened: MutableList<OnlineRow>) = rule.setContent {
        MTPlayerTheme {
            HuePage(
                name = "Site", api = null, rows = rows, loading = false, error = null, listState = rememberLazyListState(),
                strip = {}, onSearch = {}, onRetry = {}, openItem = {}, openInfo = {}, onOpenRow = { opened += it },
            )
        }
    }

    /** r44 N4 (owner): every section is a shelf with all its loaded titles; no "See all", no "Browse everything". */
    @Test fun sectionsShowAsShelvesWithoutSeeAll() {
        val opened = mutableListOf<OnlineRow>()
        show(opened)
        rule.waitForIdle()
        assertTrue("home tab selected", count("hue_tab_home") == 1)
        assertEquals("one shelf per section", 3, count("hue_shelf"))
        assertEquals("no See all", 0, count("online_see_all"))
        assertEquals("no Browse everything", 0, count("hue_browse_all"))
        assertTrue(opened.isEmpty())
    }

    /** r44 N4: an extension with one section still opens on its shelf (it used to drop to a bare grid). */
    @Test fun oneSectionIsStillAShelf() {
        rule.setContent {
            MTPlayerTheme {
                HuePage(
                    name = "Site", api = null, rows = rows.take(1), loading = false, error = null, listState = rememberLazyListState(),
                    strip = {}, onSearch = {}, onRetry = {}, openItem = {}, openInfo = {},
                )
            }
        }
        rule.waitForIdle()
        assertEquals(1, count("hue_shelf"))
    }

    @Test fun everythingAndSectionTabsStayReachable() {
        show(mutableListOf())
        rule.waitForIdle()
        rule.onNodeWithTag("hue_tab_all", true).performClick(); rule.waitForIdle()
        assertEquals(0, count("hue_shelf"))
        assertTrue("Everything = the mixed endless feed", count("hue_grid_row") > 0)
        rule.onNodeWithTag("hue_tab_1", true).performClick(); rule.waitForIdle()
        assertEquals(0, count("hue_shelf"))
        assertTrue("one section on its own", count("hue_grid_row") > 0)
        rule.onNodeWithTag("hue_tab_home", true).performClick(); rule.waitForIdle()
        assertEquals(3, count("hue_shelf"))
    }
}
