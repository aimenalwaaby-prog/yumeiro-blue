/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import dev.asfakul.yumeiro.intel.MetaCache
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 42 (owner 2026-11-29): advanced search filters on the real search screen. Two local extensions answer
 * with films that carry (or lack) a year and a score; the catalogue lane's two network calls (AniList, Yumeiro Cloud)
 * are answered locally so the run never depends on outside services. Checked: the Filters button and sheet, year +
 * score filtering, "N don't say" with one tap to show them, A–Z sort order, the catalogue row with words, browsing
 * by filters with no words, the choice kept for the profile, Clear. Log tag YuR28Filters: GR28_FILTERS_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28SearchFiltersDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR28Filters", s)
    private fun n(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun has(tag: String) = n(tag) > 0
    private fun waitTag(tag: String, ms: Long = 30_000): Boolean = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun shows(text: String) = runCatching { rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitText(text: String, gone: Boolean = false, ms: Long = 20_000) =
        runCatching { rule.waitUntil(ms) { shows(text) != gone }; true }.getOrDefault(false)
    private fun top(text: String): Float = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top
    /** Reading order in the results grid: row first, then left to right (one row holds several cards). */
    private fun before(a: String, b: String): Boolean {
        // On TV the catalogue row pushes the source results below the fold, so the lazy list has not
        // composed them yet: scroll the results to the first card before comparing positions.
        for (list in listOf("online_search_results", "online_search_groups", "online_search_combined")) {
            // Present is not enough: a title below the visible area has empty bounds (run 46333692917).
            if (rule.onAllNodesWithText(a, substring = true, useUnmergedTree = true).fetchSemanticsNodes().any { it.boundsInRoot.height > 0f }) break
            runCatching { rule.onAllNodesWithTag(list, true).onFirst().performScrollToNode(androidx.compose.ui.test.hasText(a, substring = true)) }
            rule.waitForIdle()
        }
        fun at(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
        val ra = at(a); val rb = at(b)
        return if (kotlin.math.abs(ra.top - rb.top) < 8f) ra.left < rb.left else ra.top < rb.top
    }
    private fun tap(tag: String) {
        // R31c item 9: filter sections fold; open the chip's section first, as a user would.
        sectionOf(tag)?.let { sec -> if (!has(tag) && has("sf_group_$sec")) {
            runCatching { rule.onAllNodesWithTag("sf_group_$sec", true).onFirst().performScrollTo() }
            rule.waitForIdle(); FirstRun.tapVisible(rule, "sf_group_$sec"); rule.waitForIdle()
        } }
        runCatching { rule.onAllNodesWithTag(tag, true).onFirst().performScrollTo() }
        rule.waitForIdle(); FirstRun.tapVisible(rule, tag); rule.waitForIdle()
    }

    private fun sectionOf(tag: String): String? = mapOf("sf_sort_" to "sort", "sf_status_" to "status", "sf_kind_" to "kind",
        "sf_format_" to "format", "sf_season_" to "season", "sf_score_" to "score", "sf_genre_" to "genres", "sf_eps_" to "eps",
        "sf_year_" to "year", "sf_service_" to "services", "sf_ext_" to "ext").entries.firstOrNull { tag.startsWith(it.key) }?.value

    private data class Film(val name: String, val year: Int?, val score: Double?)
    private class Local(override var name: String, private val films: List<Film>) : MainAPI() {
        override var mainUrl = "https://${name.lowercase().replace(' ', '-')}.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$mainUrl/latest" to "Latest")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, listOf(newMovieSearchResponse("$name pick", "$mainUrl/pick", TvType.Movie)))
        override suspend fun search(query: String, page: Int): SearchResponseList = newSearchResponseList(films.map { f ->
            newMovieSearchResponse(f.name, "$mainUrl/${f.name.hashCode()}", TvType.Movie) { year = f.year; f.score?.let { score = Score.from10(it) } }
        }, false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("$name title", url, TvType.Movie, url)
    }

    private val oldAni = MetaCache.aniList
    private val oldHub = MetaCache.hubGet
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())

    @Before fun setUp() {
        dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.resetForTest()
        ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "online"), Context.MODE_PRIVATE).edit().remove("search_filters_v1").commit()
        dev.asfakul.yumeiro.ui.screens.online.SearchView.resetForTest()
        dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = false
        dev.asfakul.yumeiro.ui.screens.online.SearchView.save(ctx)
        MetaCache.aniList = { _, v -> asked += "anilist " + v.toString()
            JSONObject().put("Page", JSONObject().put("media", JSONArray().put(JSONObject().put("id", 154587)
                .put("title", JSONObject().put("romaji", "Yufilt Catalogue Anime")).put("format", "TV").put("status", "FINISHED")
                .put("seasonYear", 2023).put("averageScore", 90).put("episodes", 28).put("genres", JSONArray(listOf("Fantasy")))))) }
        HubDiscover.baseForTest = "https://hub.invalid"
        MetaCache.hubGet = { p -> asked += "hub $p"
            JSONObject().put("items", JSONArray().put(JSONObject().put("type", "movie").put("id", "tm:4242").put("title", "Yufilt Catalogue Film")
                .put("year", 2024).put("rating", 8.1).put("genres", JSONArray(listOf("Drama"))))).toString() }
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(
            Local(A, listOf(Film("Yufilt Zeta Old", 2001, 8.5), Film("Yufilt Beta New", 2024, 8.0), Film("Yufilt Low Score", 2024, 4.0))),
            Local(B, listOf(Film("Yufilt Alpha Fresh", 2023, 7.6), Film("Yufilt Quiet NoYear", null, 9.0))),
        ))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        SourceHub.remove(BRIDGE)
        MetaCache.aniList = oldAni; MetaCache.hubGet = oldHub; HubDiscover.baseForTest = null
        runCatching { dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.set(ctx, dev.asfakul.yumeiro.online.search.SearchFilters()) }
        dev.asfakul.yumeiro.ui.screens.online.SearchView.grouped = true
        runCatching { dev.asfakul.yumeiro.ui.screens.online.SearchView.save(ctx) }
    }

    @Test fun advancedFilters() {
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        assertTrue("Yumix did not open · ${FirstRun.onScreen(rule)}", waitTag("online_filter", 120_000))
        FirstRun.tapVisible(rule, "topbar_search_action")
        assertTrue("search did not open", waitTag("online_search_input"))

        // The Filters button exists (fail-before: it didn't).
        val button = waitTag("online_search_filters", 10_000)
        log("GR28_FILTERS button=$button")
        assertTrue("a Filters button on the search screen · ${FirstRun.onScreen(rule).take(300)}", button)

        rule.onAllNodesWithTag("online_search_input", true).onFirst().performTextReplacement("yufilt")
        rule.onAllNodesWithTag("online_search_input", true).onFirst().performImeAction()
        rule.waitForIdle()
        val all5 = listOf("Zeta Old", "Beta New", "Low Score", "Alpha Fresh", "Quiet NoYear").all { waitText("Yufilt $it", ms = 60_000) }
        FirstRun.shot("gr28filters_before")
        assertTrue("all five results before filtering · ${FirstRun.onScreen(rule).take(400)}", all5)

        // Released 2020 and later, score 7+.
        tap("online_search_filters")
        assertTrue("the filter sheet opens", waitTag("sf_sheet", 10_000))
        val sections = listOf("sf_sort_popular", "sf_sort_top", "sf_sort_newest", "sf_sort_trending", "sf_sort_az", "sf_status_airing",
            "sf_status_finished", "sf_status_upcoming", "sf_status_cancelled", "sf_kind_anime", "sf_format_ova", "sf_season_fall", "sf_score_7",
            "sf_genre_action", "sf_eps_13_26").filter { t -> sectionOf(t)?.let { sec -> if (!has(t)) { runCatching { rule.onAllNodesWithTag("sf_group_$sec", true).onFirst().performScrollTo() }; FirstRun.tapVisible(rule, "sf_group_$sec"); rule.waitForIdle() } }
                !(has(t) || runCatching { rule.onAllNodesWithTag(t, true).onFirst().performScrollTo(); has(t) }.getOrDefault(false)) }
        log("GR28_FILTERS missing=$sections")
        assertTrue("every filter group is in the sheet, missing: $sections", sections.isEmpty())
        tap("sf_year_2020_0"); tap("sf_score_7")
        FirstRun.shot("gr28filters_sheet")
        tap("sf_apply")
        val gone = waitText("Yufilt Zeta Old", gone = true) && waitText("Yufilt Low Score", gone = true)
        val kept = shows("Yufilt Beta New") && shows("Yufilt Alpha Fresh")
        val quietHidden = !shows("Yufilt Quiet NoYear")
        val note = waitTag("sf_unknown", 10_000)
        FirstRun.shot("gr28filters_applied")
        log("GR28_FILTERS gone=$gone kept=$kept quietHidden=$quietHidden note=$note badge=${has("sf_active")}")
        assertTrue("2001 and 4.0 are filtered out", gone)
        assertTrue("2024 8.0 and 2023 7.6 stay", kept)
        assertTrue("the result without a year is held back", quietHidden)
        assertTrue("the screen says some results don't say", note)

        // One tap shows the ones that don't say.
        tap("sf_unknown_toggle")
        val quietShown = waitText("Yufilt Quiet NoYear")
        log("GR28_FILTERS quietShown=$quietShown")
        assertTrue("Show them brings the result without a year back", quietShown)
        tap("sf_unknown_toggle")

        // Catalogue lane: asked with the filters, shown as a row.
        val catalogue = waitTag("sf_catalogue", 20_000) && run {
            // Short screens (TV) fold the catalogue row into its header; open it as a user would.
            if (has("sf_catalogue_toggle") && n("sf_catalogue_hit") == 0) tap("sf_catalogue_toggle")
            runCatching { rule.waitUntil(10_000) { n("sf_catalogue_hit") >= 2 }; true }.getOrDefault(false)
        }
        val aniAsked = asked.any { it.startsWith("anilist") && "\"after\":20191231" in it && "\"score\":69" in it && "yufilt" in it }
        val hubAsked = asked.any { it.startsWith("hub /search?q=yufilt") }
        FirstRun.shot("gr28filters_catalogue")
        log("GR28_FILTERS catalogue=$catalogue aniAsked=$aniAsked hubAsked=$hubAsked asked=${asked.take(4)}")
        assertTrue("catalogue results row with both catalogues", catalogue)
        assertTrue("AniList was asked with year 2020+ and score 7+", aniAsked)
        assertTrue("the Yumeiro catalogue was asked with the words", hubAsked)

        // A–Z. Fold the catalogue row again on short screens so the source results have the room.
        if (has("sf_catalogue_toggle") && n("sf_catalogue_hit") > 0) tap("sf_catalogue_toggle")
        tap("sf_active_open"); assertTrue(waitTag("sf_sheet", 10_000))
        tap("sf_sort_az"); tap("sf_apply")
        rule.waitForIdle()
        val ordered = runCatching { rule.waitUntil(10_000) { before("Yufilt Alpha Fresh", "Yufilt Beta New") }; true }.getOrDefault(false)
        if (!ordered) log("GR28_FILTERS az nodes alpha=${runCatching { rule.onAllNodesWithText("Yufilt Alpha Fresh", substring = true, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot } }.getOrNull()} beta=${runCatching { rule.onAllNodesWithText("Yufilt Beta New", substring = true, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot } }.getOrNull()}")
        FirstRun.shot("gr28filters_az")
        log("GR28_FILTERS az=$ordered")
        assertTrue("A–Z: Alpha before Beta", ordered)

        // Kept for this profile.
        val saved = ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "online"), Context.MODE_PRIVATE).getString("search_filters_v1", "").orEmpty()
        log("GR28_FILTERS saved=$saved")
        assertTrue("the filters are saved: $saved", "\"A_Z\"" in saved && "\"yf\":2020" in saved && "\"ms\":7" in saved)

        // No words: browse the catalogues by filters. R31c item 9: the box stepped aside after the results; the icon brings it back.
        if (!has("online_search_input")) tap("online_search_open")
        assertTrue("the search icon brings the box back", waitTag("online_search_input", 10_000))
        rule.onAllNodesWithTag("online_search_input", true).onFirst().performTextReplacement("")
        rule.waitForIdle()
        val browse = waitTag("sf_browse", 20_000) && runCatching { rule.waitUntil(10_000) { n("sf_browse_hit") >= 2 }; true }.getOrDefault(false)
        val discovered = asked.any { it.startsWith("hub /discover?type=movie") && "year_from=2020" in it && "min_rating=7" in it }
        FirstRun.shot("gr28filters_browse")
        log("GR28_FILTERS browse=$browse discovered=$discovered")
        assertTrue("browse by filters with no words", browse)
        assertTrue("the catalogue was asked through discover with the filters", discovered)

        // Clear.
        tap("sf_clear")
        val cleared = !dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.current.active && waitTag("online_search_input") && !has("sf_browse")
        log("GR28_FILTERS cleared=$cleared")
        assertTrue("Clear filters turns them all off", cleared)
        log("GR28_FILTERS_RESULT PASS")
    }

    companion object {
        const val BRIDGE = "yu-r28-filters"
        const val A = "YuFilt One"
        const val B = "YuFilt Two"
    }
}
