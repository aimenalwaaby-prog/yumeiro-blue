/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 4: search results as Individual (one row per extension) or Combined (merged and de-duplicated, one card
 * per title, "N sources", a picker that opens the chosen extension's copy). Three local extensions answer with
 * overlapping titles. The choice is kept. Log tag YuR28Search: GR28_SEARCH_RESULT PASS. Shots gr28search_*.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28SearchViewDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR28Search", s)
    private fun n(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun has(tag: String) = n(tag) > 0
    private fun waitTag(tag: String, ms: Long = 30_000): Boolean = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun texts(tag: String): List<String> = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes()
        .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } } }.getOrDefault(emptyList())

    private class Local(override var name: String, private val films: List<String>) : MainAPI() {
        override var mainUrl = "https://${name.lowercase().replace(' ', '-')}.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$mainUrl/latest" to "Latest")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, listOf(newMovieSearchResponse("$name pick", "$mainUrl/pick", TvType.Movie)))
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(films.map { newMovieSearchResponse(it, "$mainUrl/${it.hashCode()}", TvType.Movie) }, false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("$name title", url, TvType.Movie, url)
    }

    @Before fun setUp() {
        dev.asfakul.yumeiro.ui.screens.online.SearchView.resetForTest()
        dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = true
        dev.asfakul.yumeiro.ui.screens.online.SearchView.save(ctx)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(
            Local(A, listOf("Yuseek Solo Leveling", "Yuseek Demon Slayer")),
            Local(B, listOf("Yuseek Solo Leveling [Dual Audio] 1080p", "Yuseek Frieren")),
            Local(C, listOf("YUSEEK SOLO LEVELING")),
        ))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        SourceHub.remove(BRIDGE)
        dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = true
        runCatching { dev.asfakul.yumeiro.ui.screens.online.SearchView.save(ctx) }
    }

    @Test fun individualAndCombinedViews() {
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        assertTrue("Yumix did not open · ${FirstRun.onScreen(rule)}", waitTag("online_filter", 120_000))
        FirstRun.tapVisible(rule, "topbar_search_action")
        assertTrue("search did not open", waitTag("online_search_input"))
        rule.onAllNodesWithTag("online_search_input", true).onFirst().performTextReplacement("yuseek")
        rule.onAllNodesWithTag("online_search_input", true).onFirst().performImeAction()
        rule.waitForIdle()
        // Individual (default): a row per extension.
        // TV run 46179771875: only the first row was composed on the 1080p TV list; the second is scrolled to.
        // TV run 46181088658: "Best match" put Beta first and Alpha below the fold, so neither row is assumed first.
        runCatching { rule.waitUntil(60_000) { has("online_search_group_$A") || has("online_search_group_$B") } }
        fun row(x: String) = waitTag("online_search_group_$x", 5_000) || run { FirstRun.scrollTo(rule, "online_search_group_$x"); waitTag("online_search_group_$x", 20_000) }
        val individual = row(A) && row(B)
        // R31c item 9: the view chips left the results page for the Filters sheet.
        val offPage = !has("online_search_mode_grouped") && !has("online_search_mode_mixed")
        assertTrue("no Individual / Combined row on the results page", offPage)
        FirstRun.tapVisible(rule, "online_search_filters"); rule.waitForIdle()
        assertTrue("the Filters sheet opens", waitTag("sf_sheet", 10_000))
        val chips = waitTag("online_search_mode_grouped", 5_000) && has("online_search_mode_mixed")
        val chipText = texts("online_search_mode_grouped") + texts("online_search_mode_mixed")
        FirstRun.shot("gr28search_individual")
        log("GR28_SEARCH individual=$individual chips=$chips text=$chipText")
        assertTrue("Individual view: a row per extension · ${FirstRun.onScreen(rule).take(300)}", individual)

        // Combined: one card per title, Solo Leveling found on three extensions.
        FirstRun.tapVisible(rule, "online_search_mode_mixed"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "sf_apply"); rule.waitForIdle()
        val combined = waitTag("online_search_combined", 10_000)
        runCatching { rule.waitUntil(20_000) { n("online_search_combined_card") >= 3 } }
        val cards = n("online_search_combined_card")
        val counts = texts("online_search_combined_count")
        FirstRun.shot("gr28search_combined")
        log("GR28_SEARCH combined=$combined cards=$cards counts=$counts saved=${dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped}")
        assertTrue("Combined view shows", combined)
        assertEquals("5 results, 3 of them one title → 3 cards", 3, cards)
        assertTrue("the shared title says 3 sources: $counts", counts.any { it.startsWith("3") })
        assertTrue("no Individual rows in Combined", !has("online_search_group_$A"))

        // The shared card asks which extension to open.
        // The "3 sources" line sits inside the shared card; tapping it taps the card (low-RAM run 46179675893: the
        // line's centre fell outside the poster node's bounds, so the bounds match found nothing).
        val count = rule.onAllNodesWithTag("online_search_combined_count", true)
        assertTrue("the 3-source card is there", count.fetchSemanticsNodes().isNotEmpty())
        // Low-RAM run 46181093487: the card sat below the small screen's fold, so the tap landed outside the window.
        runCatching { count.onFirst().performScrollTo() }; rule.waitForIdle()
        count.onFirst().performClick(); rule.waitForIdle()
        val sheet = waitTag("online_search_combined_sheet", 10_000)
        val picks = listOf(A, B, C).map { has("online_search_combined_pick_$it") }
        FirstRun.shot("gr28search_pick")
        log("GR28_SEARCH sheet=$sheet picks=$picks")
        assertTrue("picker opens", sheet)
        assertTrue("picker lists all three extensions: $picks", picks.all { it })
        val before = OnlineRepository.previews.keys.any { it.startsWith("$B|") }
        FirstRun.tapVisible(rule, "online_search_combined_pick_$B"); rule.waitForIdle()
        val opened = !before && runCatching { rule.waitUntil(30_000) { OnlineRepository.previews.keys.any { it.startsWith("$B|") } }; true }.getOrDefault(false)
        log("GR28_SEARCH opened=$opened")
        assertTrue("the chosen extension's copy opens", opened)

        // The choice is kept for the next search.
        assertTrue("Combined is remembered", !dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped)
        log("GR28_SEARCH_RESULT PASS")
    }

    companion object {
        const val BRIDGE = "yu-r28-search"
        const val A = "YuSeek Alpha"
        const val B = "YuSeek Beta"
        const val C = "YuSeek Gamma"
    }
}
