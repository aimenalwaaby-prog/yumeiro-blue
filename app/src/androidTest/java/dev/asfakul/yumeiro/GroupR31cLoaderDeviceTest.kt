/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r31c group S (item 10, second half): "stream loading skeleton must match the details page, not the player".
 * A CloudStream extension in the app's own engine answers slowly (8 s), so the opening layer stays up while it loads.
 *  a a title from a source never opened before: the loader is the title page's skeleton (its hero with the tapped
 *    card's poster and name, the online_detail_loading placeholders), no 16:9 player area;
 *  b a media link (plays straight away): the watch page loader with its player area stays.
 * Log tag YuR31cLoader, lines `R31CS_LOADER <check> PASS|FAIL`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31cLoaderDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val tag = System.nanoTime().toString().takeLast(6)
    private val api = "YuSlow $tag"
    private val base = "https://slow$tag.invalid"
    private fun log(s: String) = Log.i("YuR31cLoader", s)
    private val results = mutableListOf<Pair<String, Boolean>>()
    private fun check(name: String, ok: Boolean, info: String = "") {
        results += name to ok; log("R31CS_LOADER $name ${if (ok) "PASS" else "FAIL"} $info")
        if (!ok) FirstRun.shot("r31cs_loader_fail_$name")
    }

    class Slow(override var name: String, override var mainUrl: String) : MainAPI() {
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse {
            kotlinx.coroutines.delay(8_000)
            return newAnimeLoadResponse("Slow title", url, TvType.Anime) {
                addEpisodes(DubStatus.Subbed, (1..3).map { e -> newEpisode("$url/e$e", { episode = e; season = 1 }, false) })
            }
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    @After fun tearDown() { rule.runOnUiThread { OnlineSession.cancelOpening() }; SourceHub.remove(BRIDGE) }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun inOpening(t: String) = rule.onAllNodes(hasTestTag(t) and hasAnyAncestor(hasTestTag("online_opening")), true).fetchSemanticsNodes().isNotEmpty()
    private fun waitOk(ms: Long = 15_000, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)

    @Test fun streamLoaderMatchesTheDetailsPage() {
        FirstRun.toTabs(rule)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Slow(api, base)))

        // a: a title on a source the app has not opened before (the neutral case).
        val title = OnlineItem("Slow Show $tag", "$base/title/1", api, null, type = "Anime", year = 2026)
        rule.runOnUiThread { OnlineSession.open(rule.activity, title) {} }
        check("a_opening_shown", waitOk { has("online_opening") })
        rule.waitForIdle()
        check("a_title_page_hero", inOpening("online_detail_hero") && inOpening("online_detail_poster"))
        check("a_title_page_placeholders", inOpening("online_detail_loading"))
        check("a_card_name_shown", rule.onAllNodes(hasTestTag("online_detail_title") and hasAnyAncestor(hasTestTag("online_opening")), true).fetchSemanticsNodes().isNotEmpty())
        check("a_no_player_area", !inOpening("watch_skeleton_neutral") && !inOpening("watch_skeleton") && !inOpening("watch_title"))
        FirstRun.shot("r31cs_loader_a_title")
        rule.runOnUiThread { OnlineSession.cancelOpening() }
        check("a_cancel_closes", waitOk(5_000) { !has("online_opening") })

        // b: a media link plays straight away: the watch page loader stays.
        val direct = OnlineItem("Direct clip $tag", "$base/v/clip.m3u8", api, null, type = null)
        rule.runOnUiThread { OnlineSession.open(rule.activity, direct) {} }
        check("b_opening_shown", waitOk { has("online_opening") })
        rule.waitForIdle()
        check("b_watch_loader_for_direct", !inOpening("online_detail_hero"))
        FirstRun.shot("r31cs_loader_b_direct")
        rule.runOnUiThread { OnlineSession.cancelOpening() }

        val failed = results.filter { !it.second }.map { it.first }
        log("R31CS_LOADER_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("r31c S item 10 loader checks failed: $failed", failed.isEmpty())
    }

    private companion object { const val BRIDGE = "yu-r31c-loader" }
}
