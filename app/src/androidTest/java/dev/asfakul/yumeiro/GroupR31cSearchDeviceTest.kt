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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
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
import dev.asfakul.yumeiro.intel.MetaCache
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.blacksource.BlackSource
import dev.asfakul.yumeiro.online.search.SearchFilters
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r31c group R (item 9) on the real app: Yumix search, then BlackSource from its header.
 *  a  after the results arrive the search box steps aside; the search icon next to Filters brings it back;
 *  b  no Individual / Combined / order row on the results page; those chips sit in the Filters sheet;
 *  c  filter sections fold (a section with nothing chosen starts closed and opens on tap);
 *  d  Kind is a multi-select (Anime and Movies both on, saved as two kinds);
 *  e  BlackSource: the filter chips live in the same folding sheet, and its words box steps aside after the answer
 *     and comes back from its search icon.
 * Network calls (AniList, Yumeiro Cloud) are answered locally. Log tag YuR31cSearch, lines `R31CR <check> PASS|FAIL`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31cSearchDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR31cSearch", s)
    private val results = mutableListOf<Pair<String, Boolean>>()
    private fun check(name: String, ok: Boolean, info: String = "") {
        results += name to ok; log("R31CR $name ${if (ok) "PASS" else "FAIL"} $info")
    }
    private fun n(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun has(tag: String) = n(tag) > 0
    private fun waitTag(tag: String, ms: Long = 30_000) = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun waitGone(tag: String, ms: Long = 15_000) = runCatching { rule.waitUntil(ms) { !has(tag) }; true }.getOrDefault(false)
    private fun shows(text: String) = runCatching { rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun selected(tag: String) = runCatching {
        rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().config.getOrNull(SemanticsProperties.Selected) == true
    }.getOrDefault(false)
    private fun tap(tag: String) {
        runCatching { rule.onAllNodesWithTag(tag, true).onFirst().performScrollTo() }
        rule.waitForIdle(); FirstRun.tapVisible(rule, tag); rule.waitForIdle()
    }

    private class Local(override var name: String, private val films: List<Pair<String, TvType>>) : MainAPI() {
        override var mainUrl = "https://${name.lowercase().replace(' ', '-')}.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie, TvType.Anime)
        override val mainPage = mainPageOf("$mainUrl/latest" to "Latest")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, listOf(newMovieSearchResponse("$name pick", "$mainUrl/pick", TvType.Movie)))
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(films.map { (f, t) -> newMovieSearchResponse(f, "$mainUrl/${f.hashCode()}", t) }, false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("$name title", url, TvType.Movie, url)
    }

    private val oldAni = MetaCache.aniList
    private val oldHub = MetaCache.hubGet
    private lateinit var server: MockWebServer

    @Before fun setUp() {
        dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.resetForTest()
        ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "online"), Context.MODE_PRIVATE).edit().remove("search_filters_v1").commit()
        dev.asfakul.yumeiro.ui.screens.online.SearchView.resetForTest()
        MetaCache.aniList = { _, _ -> JSONObject().put("Page", JSONObject().put("media", JSONArray())) }
        HubDiscover.baseForTest = "https://hub.invalid"
        MetaCache.hubGet = { _ -> JSONObject().put("items", JSONArray()).toString() }
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(
            Local("YuR31 One", listOf("Yur31 Anime Show" to TvType.Anime, "Yur31 Film" to TvType.Movie)),
            Local("YuR31 Two", listOf("Yur31 Other Film" to TvType.Movie)),
        ))
        OnlineRepository.clearCaches()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath == "/v1/blacksource/search") MockResponse.Builder().addHeader("Content-Type", "application/json").body(
                    """{"items":[{"id":154587,"title":"Yur31 Sousou","english":"Yur31 Journey","format":"TV","year":2023,"episodes":28,
                    "genres":["Adventure","Fantasy"],"tags":[],"demographic":"Shounen"}],"more":false}""").build()
                else MockResponse.Builder().code(404).build()
        }
        server.start()
        BlackSource.baseForTest = server.url("/v1/blacksource").toString().trimEnd('/')
        BlackSource.aniListForTest = "http://127.0.0.1:9/"
        ctx.getSharedPreferences("blacksource", Context.MODE_PRIVATE).edit().putBoolean("opted_in", true).commit()
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        SourceHub.remove(BRIDGE)
        MetaCache.aniList = oldAni; MetaCache.hubGet = oldHub; HubDiscover.baseForTest = null
        BlackSource.baseForTest = null; BlackSource.aniListForTest = null
        ctx.getSharedPreferences("blacksource", Context.MODE_PRIVATE).edit().clear().commit()
        runCatching { server.close() }
        runCatching { dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.set(ctx, SearchFilters()) }
    }

    @Test fun searchAndFilters() {
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        assertTrue("Yumix did not open · ${FirstRun.onScreen(rule)}", waitTag("online_filter", 120_000))
        FirstRun.tapVisible(rule, "topbar_search_action")
        assertTrue("search did not open", waitTag("online_search_input"))
        rule.onAllNodesWithTag("online_search_input", true).onFirst().performTextReplacement("yur31")
        rule.onAllNodesWithTag("online_search_input", true).onFirst().performImeAction()
        rule.waitForIdle()
        val answered = runCatching { rule.waitUntil(60_000) { shows("Yur31 Film") || shows("Yur31 Other Film") }; true }.getOrDefault(false)
        check("a_results", answered)

        // a: the box steps aside, the subtitle keeps the words, the icon brings the box back.
        check("a_box_hides", waitGone("online_search_input"), FirstRun.onScreen(rule).take(200))
        check("a_words_in_header", shows("“yur31”"))
        check("a_icon_next_to_filters", has("online_search_open") && has("online_search_filters"))
        FirstRun.shot("r31cR_results")
        tap("online_search_open")
        check("a_icon_brings_box", waitTag("online_search_input", 10_000))
        tap("online_search_open")
        check("a_icon_closes_box", waitGone("online_search_input"))

        // b: no view row on the page; it is in the sheet.
        check("b_no_row_on_page", !has("online_search_view") && !has("online_search_mode_grouped") && !has("online_search_sort_best"))
        tap("online_search_filters")
        val sheet = waitTag("sf_sheet", 10_000)
        check("b_sheet", sheet)
        check("b_view_in_sheet", has("online_search_mode_grouped") && has("online_search_mode_mixed") && has("online_search_sort_best"))

        // c: sections fold.
        val closed = has("sf_group_genres") && !has("sf_genre_action")
        tap("sf_group_genres")
        val opened = waitTag("sf_genre_action", 5_000)
        tap("sf_group_genres")
        val shut = waitGone("sf_genre_action", 5_000)
        check("c_sections_fold", closed && opened && shut, "closed=$closed opened=$opened shut=$shut")
        val header = runCatching { rule.onAllNodesWithTag("sf_group_genres", true).fetchSemanticsNodes().first().size.height }.getOrDefault(0)
        check("c_header_48dp", header >= (48 * ctx.resources.displayMetrics.density).toInt() - 1, "h=$header")

        // d: Kind is a multi-select.
        tap("sf_group_kind")
        tap("sf_kind_anime"); tap("sf_kind_movie")
        val both = selected("sf_kind_anime") && selected("sf_kind_movie") && !selected("sf_kind_all")
        FirstRun.shot("r31cR_sheet")
        check("d_two_kinds_on", both)
        tap("sf_apply")
        val kept = runCatching { rule.waitUntil(5_000) { dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.current.kinds == setOf(SearchFilters.Kind.ANIME, SearchFilters.Kind.MOVIE) }; true }.getOrDefault(false)
        check("d_saved_as_two_kinds", kept, "${dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.current.kinds}")
        runCatching { dev.asfakul.yumeiro.ui.screens.online.SearchFilterStore.set(ctx, SearchFilters()) }; rule.waitForIdle()

        // e: BlackSource.
        tap("online_search_blacksource")
        check("e_bs_open", waitTag("blacksource_screen", 10_000))
        check("e_bs_chips_not_on_page", !has("bs_genre_Fantasy") && !has("bs_more") && has("bs_filters") && has("bs_search_open"))
        rule.onAllNodesWithTag("blacksource_words", true).onFirst().performTextReplacement("yur31")
        tap("bs_filters")
        check("e_bs_sheet", waitTag("bs_filters_sheet", 10_000))
        val demoClosed = has("sf_group_bs_demo") && !has("bs_demo_Shounen")
        tap("bs_genre_Fantasy")
        tap("sf_group_bs_demo")
        val demoOpen = waitTag("bs_demo_Shounen", 5_000)
        check("e_bs_sections_fold", demoClosed && demoOpen && has("bs_genre_Fantasy"))
        tap("bs_sheet_search")
        val listed = runCatching { rule.waitUntil(30_000) { has("blacksource_title") }; true }.getOrDefault(false)
        check("e_bs_results", listed)
        check("e_bs_box_hides", waitGone("blacksource_words"))
        FirstRun.shot("r31cR_blacksource")
        tap("bs_search_open")
        check("e_bs_icon_brings_box", waitTag("blacksource_words", 10_000))

        val failed = results.filter { !it.second }.map { it.first }
        log("R31CR_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("failed: $failed", failed.isEmpty())
    }

    companion object { const val BRIDGE = "yu-r31c-search" }
}
