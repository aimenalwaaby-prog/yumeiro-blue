/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.upcoming.Upcoming
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import dev.asfakul.yumeiro.ui.screens.online.UpcomingBanner
import dev.asfakul.yumeiro.ui.screens.online.UpcomingScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

/**
 * R28 item 48 on the real screens (phones and TV). Log tag YuR28Upcoming; one line per check (PASS / FAIL), then
 * the test fails with every failed check listed.
 *  a: Yumix "Coming up" while loading shows its own shape (header + three carousel cards, 205 dp), not the old
 *     one-line "Upcoming" entry.
 *  b: the Upcoming page: a fourth "More" filter button (audio, on my sources, service, channel, sort); several
 *     genres at once (all must match) with removable chips; a Web series type; a time window up to 3 months;
 *     sort by title; industries (Tollywood = origin IN + language te asked of Yumeiro Cloud) and languages; the
 *     page's own loading shape (carousel + 48x72 rows) while that list loads.
 * Yumeiro Cloud is a local MockWebServer (delayed, so the loading shape can be seen); the worldwide calendar is a
 * saved Simkl list written before the page opens.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR28UpcomingDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.now()
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<String>()
    private val failures = ArrayList<String>()

    private fun log(s: String) = Log.i("YuR28Upcoming", s)
    private fun check(name: String, ok: Boolean, detail: String = "") {
        log("GR28_UPCOMING $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) failures += "$name $detail"
    }
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun tap(tag: String) {
        val n = rule.onAllNodesWithTag(tag, true)[0]
        runCatching { n.performScrollTo() }
        n.performClick(); rule.waitForIdle()
    }
    private fun tryWait(ms: Long, cond: () -> Boolean): Boolean = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
    private fun texts(tag: String): List<String> = rule.onAllNodesWithTag(tag, false).fetchSemanticsNodes()
        .map { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty() }
    private val titleRe = Regex("YuR \\w+ \\w+")
    /** Every entry title in list order (the list is scrolled through: a TV screen shows only a few rows). */
    private fun titles(): List<String> {
        val out = LinkedHashSet<String>()
        fun grab() = texts("upcoming_entry").forEach { t -> out += titleRe.find(t)?.value ?: t }
        grab()
        val list = rule.onAllNodesWithTag("upcoming_list", true)
        if (list.fetchSemanticsNodes().isNotEmpty()) {
            for (i in 0 until 12) { if (runCatching { list[0].performScrollToIndex(i) }.isFailure) break; rule.waitForIdle(); grab() }
            runCatching { list[0].performScrollToIndex(0) }; rule.waitForIdle()
        }
        return out.toList()
    }
    private fun sheet(button: String, sheet: String): Boolean {
        tap(button); return tryWait(5_000) { count(sheet) > 0 }
    }
    private fun done(sheet: String) {
        if (count("${sheet}_done") > 0) tap("${sheet}_done")
        if (count(sheet) > 0) androidx.test.espresso.Espresso.pressBack()
        tryWait(5_000) { count(sheet) == 0 }
    }

    private fun entry(t: String, day: Long, rank: Int, genres: List<String>) =
        Upcoming.Entry(t, today.plusDays(day), rank, null, 1, 2, null, t.hashCode().toLong(), country = "US", genres = genres)

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requests += path + "?" + (request.url.encodedQuery ?: "")
                val body = when (path) {
                    "/v1/hub/discover" -> {
                        Thread.sleep(2_500) // long enough to see the loading shape
                        val q = request.url
                        val tag = listOfNotNull(q.queryParameter("origin"), q.queryParameter("lang")).joinToString(" ")
                        if (q.queryParameter("page") != "1") """{"items":[],"hasNext":false}"""
                        else """{"items":[""" + (1..5).joinToString(",") { i ->
                            """{"id":"tv:${600 + i}","type":"tv","title":"YuR Hub $i $tag","date":"${today.plusDays(i.toLong())}","lang":"${q.queryParameter("lang") ?: "en"}","genres":["Drama"]}"""
                        } + """],"hasNext":false}"""
                    }
                    "/v1/hub/providers" -> """{"providers":[{"id":8,"name":"YuR Stream"},{"id":122,"name":"YuR Star"}]}"""
                    else -> return MockResponse.Builder().code(404).body("{}").build()
                }
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()
            }
        }
        server.start()
        HubDiscover.baseForTest = "http://${server.hostName}:${server.port}/v1/hub"
        HubDiscover.clearCache()
        ctx.cacheDir.listFiles()?.filter { it.name.startsWith("upcoming_") }?.forEach(File::delete)
        ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "upcoming"), android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() { HubDiscover.baseForTest = null; HubDiscover.clearCache(); runCatching { server.close() } }

    @Test fun a_comingUpLoadsInItsOwnShape() {
        // No saved calendar: the card waits for Simkl. Until then it must look like the card it becomes.
        rule.setContent { MTPlayerTheme { UpcomingBanner(onOpenUpcoming = {}, onSearch = {}) } }
        val seen = tryWait(5_000) { count("upcoming_banner_loading") > 0 || count("online_upcoming_entry") > 0 || count("upcoming_banner") > 0 }
        val loading = count("upcoming_banner_loading"); val old = count("online_upcoming_entry"); val cards = count("upcoming_banner_loading_card")
        FirstRun.shot("gr28_upcoming_banner_loading")
        check("a_banner_skeleton", seen && loading == 1 && old == 0 && cards == 3, "loading=$loading oldEntry=$old cards=$cards banner=${count("upcoming_banner")}")
        if (cards > 0) {
            val h = rule.onAllNodesWithTag("upcoming_banner_loading_card", true).fetchSemanticsNodes()[0].size.height
            val dp = h / ctx.resources.displayMetrics.density
            check("a_banner_skeleton_height", dp in 200f..210f, "height=${dp}dp")
        }
        assertTrue("R28 item 48 a: ${failures.joinToString(" | ")}", failures.isEmpty())
    }

    @Test fun b_upcomingFiltersAreWideAndDeep() {
        val list = listOf(
            entry("YuR Drama One", 1, 1, listOf("Drama")),
            entry("YuR Comedy Two", 2, 2, listOf("Comedy")),
            entry("YuR Both Three", 3, 3, listOf("Drama", "Comedy")),
            entry("YuR Late Four", 75, 4, listOf("Drama")),
        )
        File(ctx.cacheDir, "upcoming_${Upcoming.Kind.SERIES.file}.json").writeText(Upcoming.encodeCache(list))
        rule.setContent { MTPlayerTheme { UpcomingScreen(onBack = {}, onSearch = {}) } }
        check("b_page_lists", tryWait(10_000) { count("upcoming_entry") >= 3 }, "entries=${count("upcoming_entry")}")
        log("GR28_UPCOMING titles=${titles()}")

        check("b_more_button", count("upcoming_more_button") == 1)

        // Genres: several at once, all must match.
        if (sheet("upcoming_category_button", "upcoming_category_sheet")) {
            check("b_web_series_type", count("upcoming_kind_web") == 1)
            tap("upcoming_genre_drama"); tap("upcoming_genre_comedy")
            check("b_genres_multi", count("upcoming_genre_drama") == 1, "")
            done("upcoming_category_sheet")
            tryWait(3_000) { titles() == listOf("YuR Both Three") }
            check("b_genres_all_must_match", titles() == listOf("YuR Both Three"), "titles=${titles()}")
            check("b_active_chips", count("upcoming_active_genre_drama") == 1 && count("upcoming_active_genre_comedy") == 1,
                "drama=${count("upcoming_active_genre_drama")} comedy=${count("upcoming_active_genre_comedy")}")
            FirstRun.shot("gr28_upcoming_genres")
            if (count("upcoming_active_genre_comedy") > 0) {
                tap("upcoming_active_genre_comedy")
                tryWait(3_000) { titles().size == 2 }
                check("b_chip_removes", titles() == listOf("YuR Drama One", "YuR Both Three"), "titles=${titles()}")
            }
            if (count("upcoming_clear_all") > 0) tap("upcoming_clear_all") else if (count("upcoming_active_genre_drama") > 0) tap("upcoming_active_genre_drama")
        } else check("b_category_sheet", false)

        // Window: two months by default (75 days out is hidden), three months shows it.
        check("b_window_default", "YuR Late Four" !in titles(), "titles=${titles()}")
        if (sheet("upcoming_date_button", "upcoming_date_sheet")) {
            check("b_window_options", count("upcoming_window_7") == 1 && count("upcoming_window_90") == 1)
            if (count("upcoming_window_90") > 0) tap("upcoming_window_90")
            done("upcoming_date_sheet")
            tryWait(3_000) { "YuR Late Four" in titles() }
            check("b_window_90", "YuR Late Four" in titles(), "titles=${titles()}")
        } else check("b_date_sheet", false)

        // More: audio, on my sources, services, sort.
        if (count("upcoming_more_button") > 0 && sheet("upcoming_more_button", "upcoming_more_sheet")) {
            check("b_more_audio", count("upcoming_audio_dub") == 1 && count("upcoming_audio_sub") == 1)
            check("b_more_on_sources", count("upcoming_on_sources") == 1 && count("upcoming_sources_note") == 1)
            check("b_more_services", tryWait(8_000) { count("upcoming_service_8") == 1 }, "services=${count("upcoming_service_8")}")
            FirstRun.shot("gr28_upcoming_more")
            tap("upcoming_sort_title")
            done("upcoming_more_sheet")
            val want = listOf("YuR Both Three", "YuR Comedy Two", "YuR Drama One", "YuR Late Four")
            tryWait(3_000) { titles() == want }
            check("b_sort_title", titles() == want, "titles=${titles()}")
        } else check("b_more_sheet", false)

        // Industry: Tollywood asks Yumeiro Cloud for Indian series in Telugu; the page shows its loading shape.
        if (sheet("upcoming_country_button", "upcoming_country_sheet")) {
            check("b_industries", count("upcoming_industry_tollywood") == 1 && count("upcoming_industry_sandalwood") == 1 && count("upcoming_industry_bollywood") == 1)
            check("b_languages", count("upcoming_lang_te") == 1 && count("upcoming_lang_search") == 1)
            if (count("upcoming_industry_tollywood") > 0) {
                tap("upcoming_industry_tollywood")
                done("upcoming_country_sheet")
                val sawLoading = tryWait(2_000) { count("upcoming_loading") > 0 }
                val rows = count("upcoming_loading_row"); val cards = count("upcoming_loading_carousel_card")
                FirstRun.shot("gr28_upcoming_loading")
                check("b_page_skeleton", sawLoading && rows >= 3 && cards == 3, "loading=$sawLoading rows=$rows cards=$cards")
                tryWait(15_000) { titles().any { "YuR Hub" in it } }
                val asked = requests.any { it.startsWith("/v1/hub/discover") && "type=tv" in it && "origin=IN" in it && "lang=te" in it && "sort=upcoming" in it }
                check("b_tollywood_query", asked, "requests=${requests.filter { "discover" in it }.take(3)}")
                check("b_tollywood_list", titles().any { "YuR Hub" in it }, "titles=${texts("upcoming_entry").take(3)}")
                check("b_country_button_label", texts("upcoming_country_button").any { "Tollywood" in it } ||
                    rule.onAllNodesWithTag("upcoming_country_button", true).fetchSemanticsNodes().any { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { "Tollywood" in it } == true })
                check("b_active_industry", count("upcoming_active_industry") == 1)
                FirstRun.shot("gr28_upcoming_tollywood")
            }
        } else check("b_country_sheet", false)

        // Saved per profile: the page opens again with the same filter.
        val saved = ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "upcoming"), android.content.Context.MODE_PRIVATE).getString("query", null)
        check("b_saved", saved?.contains("tollywood") == true && saved.contains("TITLE"), "saved=$saved")
        assertTrue("R28 item 48 b: ${failures.joinToString(" | ")}", failures.isEmpty())
    }
}
