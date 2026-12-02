/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.search.CatalogueSearch
import dev.asfakul.yumeiro.online.search.SearchFilters
import dev.asfakul.yumeiro.online.search.SearchFilters.Kind
import dev.asfakul.yumeiro.ui.screens.online.FilterSection
import dev.asfakul.yumeiro.ui.screens.online.joined
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * r31c group R (item 9): Yumix search and BlackSource. The search box steps aside once there are results and comes
 * back from the search icon next to Filters; the Individual / Combined / order row left the results page for the
 * Filters sheet; filter sections fold; Kind is a multi-select. Same for BlackSource.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GroupR31cSearchTest {
    @get:Rule val compose = createComposeRule()

    private fun src(path: String) = File("src/main/java/dev/asfakul/yumeiro/$path").readText()
    private fun item(name: String, type: String?) = OnlineItem(name = name, url = "u/$name", api = "X", posterUrl = null, type = type)

    @Test fun a_kindIsMultiSelect() {
        val list = listOf(item("A", "Anime"), item("M", "Movie"), item("S", "TV Series"))
        assertEquals(listOf("A", "M"), SearchFilters(kinds = setOf(Kind.ANIME, Kind.MOVIE)).applyTo(list).items.map { it.name })
        assertEquals(3, SearchFilters().applyTo(list).items.size)
        // Each kind counts on the Filters badge; ALL is never kept as a choice.
        assertEquals(2, SearchFilters(kinds = setOf(Kind.ANIME, Kind.SERIES)).count)
        assertEquals(emptySet<Kind>(), SearchFilters(kinds = setOf(Kind.ALL)).cleaned().kinds)
        assertTrue(SearchFilters().wants(Kind.MOVIE))
        assertFalse(SearchFilters(kinds = setOf(Kind.ANIME)).wants(Kind.MOVIE))
    }

    @Test fun b_savedKindsRoundTripAndOldSingleKindStillReads() {
        val f = SearchFilters(kinds = setOf(Kind.ANIME, Kind.MOVIE))
        assertEquals(f, SearchFilters.decode(f.encode()))
        // A choice saved before r31c ("kind": one value) is read as that one kind.
        assertEquals(setOf(Kind.SERIES), SearchFilters.decode("""{"v":1,"kind":"SERIES"}""").kinds)
    }

    @Test fun c_catalogueLanesFollowSeveralKinds() {
        // Anime + Movies: AniList for the anime, the TMDB lane for films only.
        val both = SearchFilters(kinds = setOf(Kind.ANIME, Kind.MOVIE))
        assertNotNull(CatalogueSearch.aniVars("x", both))
        assertEquals(listOf("movie") to null, CatalogueSearch.tmdbKinds("x", both))
        // Movies + Series: no AniList, both TMDB kinds.
        val films = SearchFilters(kinds = setOf(Kind.MOVIE, Kind.SERIES))
        assertNull(CatalogueSearch.aniVars("x", films))
        assertEquals(listOf("movie", "tv") to null, CatalogueSearch.tmdbKinds("x", films))
        // Anime alone keeps TMDB out, as before.
        assertEquals(CatalogueSearch.Skip.TMDB_ANIME_ONLY, CatalogueSearch.tmdbKinds("x", SearchFilters(kinds = setOf(Kind.ANIME))).second)
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Test fun d_sectionsFoldAndSayWhatIsChosen() {
        compose.setContent {
            MTPlayerTheme {
                androidx.compose.foundation.layout.Column {
                    FilterSection("one", "Genres", null, summary = null) { Text("chip one") }
                    FilterSection("two", "Status", null, summary = "Airing") { Text("chip two") }
                }
            }
        }
        // Nothing chosen: starts closed. A choice: starts open, and its header says it.
        assertEquals(0, compose.onAllNodesWithTag("sf_group_one_body", true).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithTag("sf_group_two_body", true).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithTag("sf_group_two_summary", true).fetchSemanticsNodes().size)
        compose.onNodeWithTag("sf_group_one", true).performClick(); compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithTag("sf_group_one_body", true).fetchSemanticsNodes().size)
        compose.onNodeWithTag("sf_group_two", true).performClick(); compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("sf_group_two_body", true).fetchSemanticsNodes().size)
        assertEquals("Action, Drama", joined(listOf("Action", "Drama")))
        assertNull(joined(emptyList()))
    }

    @Test fun e_viewRowLeftTheResultsPage() {
        val page = src("ui/screens/online/OnlineSearchScreen.kt")
        assertFalse("the Individual / Combined row is gone from the results", "SearchViewBar" in page)
        assertTrue("the Filters sheet carries the view on Yumix search", "view = true" in page)
        val sheet = src("ui/screens/online/SearchFiltersUi.kt")
        assertTrue("online_search_mode_grouped" in sheet && "online_search_sort_" in sheet)
        // The search box sits behind the search icon next to Filters, on Yumix and on BlackSource.
        assertTrue("online_search_open" in page && "showField" in page)
        val bs = src("ui/screens/online/BlackSourceScreen.kt")
        assertTrue("bs_search_open" in bs && "bs_filters" in bs && "FilterSection(" in bs)
        assertFalse("no More filters toggle left", "bs_more" in bs)
    }
}
