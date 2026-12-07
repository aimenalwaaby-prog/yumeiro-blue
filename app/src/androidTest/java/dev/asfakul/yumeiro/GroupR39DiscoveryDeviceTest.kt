/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.SourceMarket
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r37 items 2-3 in the real app: Providers → Script repos → Discover lists the script repositories (Nuvio, Vega,
 * SkyStream, …) and Novel sources → Discover lists the LNReader / Legado lists, with one chip per format.
 *
 * The catalog is the real output of .github/scripts/build_source_market.py (GitHub search run on 2026-12-07),
 * shipped as the androidTest asset r39_sources.json: the published catalog on the extensions branch is rebuilt
 * from main only, so it does not carry the script / novel lists until beta reaches main. Log tag YuR39Disc.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39DiscoveryDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val test = InstrumentationRegistry.getInstrumentation().context
    private fun log(s: String) = Log.i("YuR39Disc", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun texts(part: String) = rule.onAllNodesWithText(part, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r39_disc_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun scrollIn(list: String, tag: String) { runCatching { rule.onNodeWithTag(list, true).performScrollToNode(hasTestTag(tag)) }; settle(400) }

    private lateinit var catalog: SourceMarket.Catalog

    @Before fun market() {
        val text = test.assets.open("r39_sources.json").bufferedReader().use { it.readText() }
        catalog = SourceMarket.parse(text)
        // Same state a fresh download leaves: Ready and fresh, so the screen does not fetch the published file.
        val cls = SourceMarket::class.java
        @Suppress("UNCHECKED_CAST")
        val flow = cls.getDeclaredField("_state").apply { isAccessible = true }.get(SourceMarket) as kotlinx.coroutines.flow.MutableStateFlow<SourceMarket.State>
        flow.value = SourceMarket.State.Ready(catalog)
        cls.getDeclaredField("fetchedAt").apply { isAccessible = true }.setLong(SourceMarket, System.currentTimeMillis())
        log("catalog scripts=${catalog.repos[SourceMarket.Kind.SCRIPTS]?.size} novels=${catalog.repos[SourceMarket.Kind.NOVELS]?.size}")
    }

    private fun openProviders() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_home") }
        settle()
        rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_sources")); settle(400)
        FirstRun.tapVisible(rule, "settings_cat_sources")
        wait("Providers page") { has("src_home") }
        settle()
    }

    /** Opens [marketTag] if it starts folded, then checks the rows and the format chips. */
    private fun checkMarket(list: String, kind: SourceMarket.Kind, shot: String) {
        val repos = catalog.repos[kind].orEmpty()
        assertTrue("the builder found no ${kind.key} repositories", repos.isNotEmpty())
        val market = "market_${kind.key}"
        scrollIn(list, market)
        wait("Discover $market") { has(market) }
        if (rule.onAllNodesWithText("Show", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() && texts(" · ") == 0) {
            rule.onAllNodesWithText("Show", useUnmergedTree = true)[0].performClick(); settle()
        }
        val formats = SourceMarket.formatsOf(repos)
        val first = repos.sortedByDescending { it.score }.first()
        val firstLabel = " · " + SourceMarket.formatLabel(first.format)
        wait("rows in $market (${formats.joinToString()})") { texts(firstLabel) > 0 }
        FirstRun.shot("${shot}_list")
        log("${kind.key} formats=$formats rows=${repos.size} sample=${first.name}${firstLabel}")
        if (formats.size > 1) {
            for (f in formats) { scrollIn(list, "market_format_$f"); wait("chip $f") { has("market_format_$f") } }
            val f = formats.first { it != first.format }
            FirstRun.tapVisible(rule, "market_format_$f"); settle()
            val label = " · " + SourceMarket.formatLabel(f)
            wait("format $f narrows the list") { texts(label) > 0 && texts(firstLabel) == 0 }
            FirstRun.shot("${shot}_format_$f")
            FirstRun.tapVisible(rule, "market_format_$f"); settle()
            wait("chip off shows all again") { texts(firstLabel) > 0 }
        }
    }

    @Test fun a_scriptReposDiscover() {
        openProviders()
        runCatching { rule.onNodeWithTag("src_home", true).performScrollToNode(hasTestTag("src_page_scripts")) }; settle(300)
        FirstRun.tapVisible(rule, "src_page_scripts")
        wait("Script repos") { has("hub_scripts") }
        settle()
        checkMarket("hub_scripts", SourceMarket.Kind.SCRIPTS, "r39_disc_a")
        log("R39DISC_RESULT_A PASS")
    }

    @Test fun b_novelSourcesDiscover() {
        openProviders()
        runCatching { rule.onNodeWithTag("src_home", true).performScrollToNode(hasTestTag("src_page_novel_lnreader")) }; settle(300)
        FirstRun.tapVisible(rule, "src_page_novel_lnreader")
        wait("Novel sources") { has("novel_sources") }
        settle()
        checkMarket("novel_sources_list", SourceMarket.Kind.NOVELS, "r39_disc_b")
        Espresso.pressBack(); settle()
        log("R39DISC_RESULT_B PASS")
    }
}
