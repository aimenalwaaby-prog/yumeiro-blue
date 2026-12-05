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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
import dev.asfakul.yumeiro.online.YumixDefaults
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.ui.screens.online.YumixHeader
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R35 items 4/5 in the real app (phone and TV): an extension with several sections, picked in "Show videos
 * from", opens its own page with the Yumix cover-flow banner on top, and scrolling the page hides the header
 * like Yumix "All" does (TV has no floating header; there only the banner is checked). Log tag YuR35Ext.
 */
@RunWith(AndroidJUnit4::class)
class GroupR35ExtensionPageAppDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR35Ext", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 30_000) {
        val ok = runCatching { rule.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
        assertTrue("no '$tag' after ${ms}ms · ${FirstRun.onScreen(rule)}", ok)
    }

    private class Sections(override var name: String) : MainAPI() {
        override var mainUrl = "https://yu-r35-sections.invalid"
        override val hasMainPage = true
        override val supportedTypes = setOf(TvType.Movie)
        override val mainPage = mainPageOf("$mainUrl/trending" to "Trending", "$mainUrl/movies" to "Movies", "$mainUrl/latest" to "Latest Episodes")
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse =
            newHomePageResponse(request.name, (1..10).map { i ->
                newMovieSearchResponse("${request.name} title $i", "$mainUrl/${request.name.hashCode()}/$i", TvType.Movie) {
                    posterUrl = "$mainUrl/poster/${request.name.hashCode()}-$i.jpg"
                }
            })
        override suspend fun search(query: String, page: Int): SearchResponseList = newSearchResponseList(emptyList(), false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Film", url, TvType.Movie, url)
    }

    @Before fun setUp() {
        runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS") }
        YumixDefaults.resetForTest()
        ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "yumix_defaults"), Context.MODE_PRIVATE).edit().remove("picked").commit()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Sections(NAME)))
        OnlineRepository.clearCaches()
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        SourceHub.remove(BRIDGE)
        runCatching { inst.runOnMainSync { YumixDefaults.setPicked(ctx, null) } }
    }

    @Test fun extensionPageShowsBannerAndHidesHeaderOnScroll() {
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        waitTag("online_filter", 120_000)
        FirstRun.tapVisible(rule, "online_filter")
        waitTag("online_filter_sheet")
        rule.onAllNodesWithTag("online_filter_$NAME", true)[0].performClick(); rule.waitForIdle()
        waitTag("hue_page", 60_000)
        val banner = runCatching { rule.waitUntil(60_000) { has("hue_banner") }; true }.getOrDefault(false)
        log("R35EXT a_banner=$banner")
        FirstRun.shot("r35_ext_banner")
        assertTrue("item 4: the extension's own page has no banner · ${FirstRun.onScreen(rule).take(400)}", banner)

        val tv = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        if (tv) { log("R35EXT b_tv skip header (TV has no floating header)"); return }
        assertTrue("header hidden before any scroll", !YumixHeader.hidden.value)
        rule.onAllNodesWithTag("online_home_list", true)[0].performTouchInput { swipeUp() }
        runCatching { rule.waitUntil(5_000) { YumixHeader.hidden.value } }
        log("R35EXT b_hidden=${YumixHeader.hidden.value}")
        FirstRun.shot("r35_ext_scrolled")
        assertTrue("item 5: header still showing after scrolling the extension page", YumixHeader.hidden.value)
    }

    companion object {
        private const val BRIDGE = "yu-r35-ext"
        private const val NAME = "YuR35 Sections"
    }
}
