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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 18 on a real device: the market's Repos tab can be searched and filtered by provider type (a Vega repository
 * served locally sits next to the real CloudStream market repositories, its type detected from its manifest), and the
 * Script repos page searches and filters the providers inside by type and category.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28RepoDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR28Repo", s)
    private lateinit var server: MockWebServer
    private fun url() = "http://${server.hostName}:${server.port}/vega/manifest.json"
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("gr28repo_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    /** TV / short screens compose only the first rows of the list, so the section's own count is read too. */
    private fun shown(n: Int) = count("script_available") >= 1 && runCatching {
        rule.onAllNodesWithText(if (n == 3) "3 providers" else "$n of 3", substring = false, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/vega/manifest.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """[{"display_name":"Yu Anime Den","value":"yuanime","version":"1.0","type":"anime"},""" +
                        """{"display_name":"Yu Movie Hall","value":"yumovie","version":"1.0","type":"movie"},""" +
                        """{"display_name":"Yu Series Box","value":"yuseries","version":"1.0","type":"tvseries"}]""").build()
                else -> MockResponse.Builder().code(404).body("not here").build()
            }
        }
        server.start()
        runBlocking { EcosystemRegistry.addRepo(ctx, url()) }.getOrThrow()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.MARKET, true) }
    }

    @After fun tearDown() {
        runCatching { EcosystemRegistry.removeRepo(ctx, url()) }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.MARKET, false) }
        runCatching { server.close() }
    }

    @Test fun reposSearchAndTypeFiltersThenProviderFilters() {
        FirstRun.toTabs(rule)
        wait("market shortcut") { FirstRun.hasNav(rule, "nav_shortcut_market") }
        tap("nav_shortcut_market")
        wait("market") { count("market_screen") > 0 }
        tap("market_tab_repos")
        wait("repositories listed", 120_000) { count("market_repo") > 0 }
        val cloud = count("market_repo")
        FirstRun.shot("gr28repo_repos_all")

        // Type chips come from the detected types; Vega shows only the script repository.
        wait("type chips") { count("market_repo_type_vega") > 0 && count("market_repo_type_cloudstream") > 0 }
        tap("market_repo_type_vega")
        wait("only the Vega repository") { count("market_script_repo") == 1 && count("market_repo") == 0 }
        FirstRun.shot("gr28repo_type_vega")
        tap("market_repo_type_all")
        wait("all again") { count("market_repo") > 0 }

        // Search: a word that matches nothing, then the local server's address.
        tap("market_repo_search_toggle")
        wait("search field") { count("market_repo_search") > 0 }
        rule.onNodeWithTag("market_repo_search", true).performTextInput("zzqx-no-such-repo")
        wait("no match message") { count("market_repo_none") > 0 && count("market_repo") == 0 }
        rule.onNodeWithTag("market_repo_search", true).performTextReplacement(server.hostName)
        wait("search finds the Vega repository by its link") { count("market_script_repo") == 1 && count("market_repo") < cloud }
        FirstRun.shot("gr28repo_search")
        log("GR28_REPO market ok cloud=$cloud")

        // The script repository opens Script repos, where its providers can be searched and filtered.
        tap("market_script_repo")
        wait("Script repos providers", 60_000) { shown(3) }
        wait("category chips") { count("script_cat_anime") > 0 && count("script_cat_series") > 0 }
        tap("script_cat_series")
        wait("only the series provider") { shown(1) }
        tap("script_cat_series")
        wait("all providers again") { shown(3) }
        rule.onNodeWithTag("script_search", true).performTextInput("movie hall")
        wait("search finds one provider") { shown(1) }
        FirstRun.shot("gr28repo_script_search")
        log("GR28_REPO_RESULT PASS")
    }
}
