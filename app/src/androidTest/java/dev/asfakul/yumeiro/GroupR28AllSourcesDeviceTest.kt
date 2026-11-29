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
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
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
 * R28 item 39: a source installed from Sources › Script sources (here a Zangetsu provider repository served
 * locally, installed through the same EcosystemRegistry.install the screen uses) is a Yumix source: it is in
 * the feed's source list and in Yumix › "Show videos from", under its ecosystem chip, and it can be picked.
 * Log tag YuR28All.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28AllSourcesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private lateinit var server: MockWebServer
    private lateinit var url: String
    private lateinit var nuvioUrl: String
    private fun log(m: String) = Log.i("YuR28All", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("gr28all_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private val fixture = """
        function getInfo() { return { id: __SOURCE_ID, name: 'Yu All Fixture' }; }
        function getHome(opts) { return Promise.resolve([{ title: 'Fresh', items: [{ id: 'a', title: 'All Sources Show', url: 'show-a', type: 'anime' }] }]); }
        function search(query, page, opts) { return page > 1 ? [] : [{ id: 'a', title: 'All Sources Show', url: 'show-a', type: 'anime' }]; }
        function getDetail(url, opts) { return { id: 'a', title: 'All Sources Show', url: url, type: 'anime', episodes: [{ id: 'e1', number: 1, title: 'One', url: 'zz://1' }] }; }
        function getVideoSources(u) { return [{ url: 'https://cdn.example/1.mp4', quality: '720p', container: 'mp4' }]; }
    """.trimIndent()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/all/index.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """{"name":"All Sources Repo","description":"test","sources":[
                        {"id":"yuall","name":"Yu All Fixture","version":"1.0.0","type":"anime","lang":"en","file":"providers/yuall.js"}]}""").build()
                "/all/providers/yuall.js" -> MockResponse.Builder().code(200).body(fixture).build()
                "/nuvio/manifest.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """{"name":"Yu Nuvio Repo","version":"1.0.0","scrapers":[
                        {"id":"yunuvio","name":"Yu Nuvio Fixture","version":"1.0.0","filename":"yunuvio.js","supportedTypes":["movie","tv"],"enabled":true}]}""").build()
                "/nuvio/yunuvio.js" -> MockResponse.Builder().code(200).body(
                    "module.exports = { getStreams: async function (id, t) { return [{ name: 'Yu Nuvio', url: 'https://cdn.example/' + id + '.mp4' }]; } };").build()
                else -> MockResponse.Builder().code(404).body("not here").build()
            }
        }
        server.start()
        url = "http://${server.hostName}:${server.port}/all/index.json"
        nuvioUrl = "http://${server.hostName}:${server.port}/nuvio/manifest.json"
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        for (u in listOf(url, nuvioUrl)) {
            runCatching { EcosystemRegistry.state.value.installed.filter { it.repoUrl == u }.forEach { EcosystemRegistry.uninstall(ctx, it.key) } }
            runCatching { EcosystemRegistry.removeRepo(ctx, u) }
        }
        runCatching { server.close() }
    }

    @Test fun a_scriptSourceIsListedInShowVideosFrom() {
        val name = runBlocking {
            assertTrue("repo added", EcosystemRegistry.addRepo(ctx, url).isSuccess)
            val (repo, entry) = EcosystemRegistry.available(ctx).first { it.first.url == url }
            EcosystemRegistry.install(ctx, repo, entry).getOrThrow().name
        }
        val api = SourceHub.providers().firstOrNull { it.name.startsWith(name) }
        log("installed $name → ${api?.name} eco=${api?.let { SourceHub.ecosystemOf(it) }} problems=${EcosystemRegistry.problems.value}")
        assertTrue("the installed script source runs as a source", api != null)
        wait("the script source in the Yumix source list", 60_000) {
            ExtensionManager.feedProviders(OnlineSettings.adult.value, OnlineSettings.adultPrivate.value).any { it.name == api!!.name }
        }
        pickInSheet(api!!.name, "Zangetsu")
        log("GR28_ALL_RESULT_a PASS ${api.name}")
    }

    /** Opens Yumix › Show videos from, finds [name] (searching the sheet when the list is long), checks its source chip, picks it. */
    private fun pickInSheet(name: String, ecosystem: String) {
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_home"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        wait("Yumix with its filter", 120_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        val row = "online_filter_$name"
        if (!has(row) && has("online_filter-search-open")) {
            rule.onAllNodesWithTag("online_filter-search-open", true)[0].performClick(); rule.waitForIdle()
            wait("the sheet's search field") { rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction(), true).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction(), true)[0].performTextInput(name.take(8)); rule.waitForIdle()
        }
        wait("$name in Show videos from") { has(row) }
        assertTrue("$name is filed under $ecosystem: ${SourceHub.providers().firstOrNull { it.name == name }?.let { SourceHub.ecosystemOf(it) }}",
            SourceHub.providers().firstOrNull { it.name == name }?.let { SourceHub.ecosystemOf(it).label } == ecosystem)
        FirstRun.shot("gr28all_sheet_" + name.filter { it.isLetterOrDigit() })
        rule.onAllNodesWithTag(row, true)[0].performClick(); rule.waitForIdle()
        wait("Yumix narrowed to $name") { dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value == name }
    }

    /** R28 item 39: a Nuvio scraper (stream-only, no catalog of its own) installed from Script sources is its own entry too. */
    @Test fun b_streamOnlyScraperIsListedInShowVideosFrom() {
        val name = runBlocking {
            assertTrue("nuvio repo added", EcosystemRegistry.addRepo(ctx, nuvioUrl).isSuccess)
            val (repo, entry) = EcosystemRegistry.available(ctx).first { it.first.url == nuvioUrl }
            EcosystemRegistry.install(ctx, repo, entry).getOrThrow().name
        }
        wait("the scraper in the Yumix source list", 60_000) {
            ExtensionManager.feedProviders(OnlineSettings.adult.value, OnlineSettings.adultPrivate.value).any { it.name == name }
        }
        val api = SourceHub.providers().first { it.name == name }
        log("nuvio $name → home=${api.hasMainPage} rows=${api.mainPage.map { it.name }}")
        assertTrue("$name has a page to browse in Yumix", api.hasMainPage && api.mainPage.isNotEmpty())
        pickInSheet(name, "Nuvio")
        log("GR28_ALL_RESULT_b PASS $name")
    }
}
