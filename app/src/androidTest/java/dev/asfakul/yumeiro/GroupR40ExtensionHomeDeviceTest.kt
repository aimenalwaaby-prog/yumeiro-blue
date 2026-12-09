/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.ui.screens.online.HuePage
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * Item 49 on a real phone / TV emulator: one extension picked in "Show videos from" showed only its home shelves (a
 * few titles) and stopped at "Browse everything". An extension with two sections of 6 titles per page and 6 pages
 * each: scrolling its page now keeps loading its other titles below the shelves, without a tap.
 * Log tag YuR40Ext; "R40X_RESULT PASS".
 */
@RunWith(AndroidJUnit4::class)
class GroupR40ExtensionHomeDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuR40Ext", s)
    private val pages = AtomicInteger(0)

    private inner class Site : MainAPI() {
        override var name = "Yu R40 Site"
        override var mainUrl = "https://yu-r40-site.invalid"
        override val supportedTypes = setOf(TvType.Movie)
        override val hasMainPage = true
        override val mainPage = mainPageOf("$mainUrl/trending" to "Trending", "$mainUrl/new" to "New")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
            pages.incrementAndGet()
            val list = (1..PER_PAGE).map { i -> newMovieSearchResponse("${request.name} p$page #$i", "${request.data}/$page/$i", TvType.Movie) }
            return newHomePageResponse(request.name, list, hasNext = page < LAST_PAGE)
        }
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Yu", url, TvType.Movie, url)
    }

    @Test fun extensionPageKeepsLoadingItsTitlesBelowTheShelves() {
        pages.set(0)
        val api = Site()
        OnlineRepository.clearCaches()
        val rows = runBlocking { OnlineRepository.home(api, force = true) }
        log("home rows: ${rows.map { Triple(it.title, it.hasNext, it.pageData) }}")
        assertTrue("two sections on its home: ${rows.map { it.title to it.items.size }}", rows.count { it.items.isNotEmpty() } == 2)
        val homePages = pages.get()
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxSize()) {
                    HuePage(name = api.name, api = api, rows = rows, loading = false, error = null, listState = rememberLazyListState(),
                        strip = {}, onSearch = {}, onRetry = {}, openItem = {}, openInfo = {}, onOpenRow = {})
                }
            }
        }
        rule.waitForIdle()
        assertTrue("its home shelves", rule.onAllNodesWithTag("hue_shelf", true).fetchSemanticsNodes().size == 2)
        // r44 N4: the shelves page ends after the last section; the endless grid of every title is the Everything tab.
        rule.onNodeWithTag("hue_tab_all", true).performClick(); rule.waitForIdle()
        // Scroll down as a person would, to the end each time; more titles must arrive below the shelves by themselves.
        val end = SystemClock.uptimeMillis() + 60_000
        while (SystemClock.uptimeMillis() < end) {
            val total = runCatching { rule.onNodeWithTag("online_home_list").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.CollectionInfo].rowCount }.getOrDefault(-1)
            runCatching { rule.onNodeWithTag("online_home_list").performScrollToIndex(if (total > 0) total - 1 else 50) }
            rule.waitForIdle(); SystemClock.sleep(400)
            log("scrolled: rows=$total pages=${pages.get()}")
            if (rule.onAllNodesWithTag("hue_feed_end", true).fetchSemanticsNodes().isNotEmpty()) break
        }
        val reachedEnd = rule.onAllNodesWithTag("hue_feed_end", true).fetchSemanticsNodes().isNotEmpty()
        FirstRun.shot("r40x_extension_page_scrolled")
        // Everything: every title of both sections is in the grid, once.
        val gridTitles = listOf("Trending", "New").flatMap { n -> (1..LAST_PAGE).flatMap { p -> (1..PER_PAGE).map { i -> "$n p$p #$i" } }.drop(SHELF) }
        gridTitles.forEach { t ->
            val ok = runCatching { rule.onNodeWithTag("online_home_list").performScrollToNode(androidx.compose.ui.test.hasText(t)); rule.waitForIdle() }.isSuccess
            if (ok && rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().size == 1) seen += t.hashCode()
        }
        val loaded = pages.get() - homePages
        log("pages loaded while scrolling=$loaded seen=${seen.size} end=$reachedEnd")
        assertTrue("its next pages loaded while scrolling (got $loaded)", loaded >= 2 * (LAST_PAGE - 1))
        assertTrue("every title past the shelves is in the grid (${seen.size} of ${2 * (LAST_PAGE * PER_PAGE - SHELF)})", seen.size == 2 * (LAST_PAGE * PER_PAGE - SHELF))
        assertTrue("reached the end of the extension", reachedEnd)
        log("R40X_RESULT PASS")
    }

    private val seen = HashSet<Int>()

    companion object {
        const val PER_PAGE = 6
        const val LAST_PAGE = 6
        const val SHELF = 0 // r44 N4: Everything holds every title
    }
}
