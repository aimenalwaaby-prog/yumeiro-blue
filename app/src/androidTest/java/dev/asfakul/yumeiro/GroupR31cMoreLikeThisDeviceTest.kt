/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r31c group Q (item 8) on a real title page: a CloudStream extension in the app's own engine answers a title with
 * episodes and six "More like this" picks (each its own title). Scrolled down to "More like this", a tap on a pick
 * opens that title at the top of its page (its banner, name and Play in view), not where the last page was scrolled.
 * Log tag YuR31cMore, lines `R31CQ_MORE <check> PASS|FAIL`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31cMoreLikeThisDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val tag = System.nanoTime().toString().takeLast(6)
    private val show = "Yu Kin Show $tag"
    private val api = "YuKin $tag"
    private val base = "https://kin$tag.invalid"
    private val url = "$base/title/1"
    private fun log(s: String) = Log.i("YuR31cMore", s)
    private val results = mutableListOf<Pair<String, Boolean>>()
    private fun check(name: String, ok: Boolean, info: String = "") {
        results += name to ok; log("R31CQ_MORE $name ${if (ok) "PASS" else "FAIL"} $info")
        if (!ok) FirstRun.shot("r31cq_more_fail_$name")
    }

    /** Every url is a title of its own: the first one's name is [show], a pick's is "Pick n [show]". */
    class Kin(override var name: String, override var mainUrl: String, private val show: String) : MainAPI() {
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse {
            val n = url.substringAfter("/rec/", "").toIntOrNull()
            val title = if (n == null) show else "Pick $n $show"
            return newAnimeLoadResponse(title, url, TvType.Anime) {
                plot = "Kin test title."
                year = 2026
                tags = listOf("Drama")
                addEpisodes(DubStatus.Subbed, (1..14).map { e -> newEpisode("$url/e$e", { name = "Ep $e"; episode = e; season = 1 }, false) })
                // Both pages are as long (six picks), but the names differ: the first title's picks are "Pick r", a
                // pick's own are "Next r", so a page that did not change can't pass for a new one kept at the old scroll.
                recommendations = (1..6).map { r -> if (n == null) newAnimeSearchResponse("Pick $r $show", "$mainUrl/rec/$r", TvType.Anime)
                    else newAnimeSearchResponse("Next $r $show", "$mainUrl/next/$r", TvType.Anime) }
            }
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    @After fun tearDown() { SourceHub.remove(BRIDGE) }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = false, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().firstOrNull()?.let { n -> rule.runOnUiThread { n.boundsInRoot } }
    private fun settle(ms: Long = 600) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun waitOk(ms: Long = 15_000, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun height() = rule.onAllNodes(isRoot(), true).fetchSemanticsNodes().maxOf { it.size.height }

    @Test fun moreLikeThisOpensTheNewTitleAtTheTop() {
        FirstRun.toTabs(rule)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Kin(api, base, show)))
        OnlineRepository.clearCaches()
        OnlineRepository.previews["$api|$url"] = OnlineItem(show, url, api, null, type = "Anime", year = 2026)
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(url, api, show) }
        check("page_ready", waitOk(60_000) { has("online_detail_list") && has("online_detail_play") })
        settle(1_500)

        // Down to "More like this": the banner and Play are scrolled away.
        // The poster card is clickable, so its name is merged into it: match it on the merged tree.
        val pick = hasTestTag("online_poster") and hasText("Pick 2 $show", substring = true)
        // To the end of the page (the last pick), so the banner and Play are well out of view.
        val last = hasTestTag("online_poster") and hasText("Pick 6 $show", substring = true)
        val reached = runCatching { rule.onNodeWithTag("online_detail_list").performScrollToNode(last); settle(); true }
            .onFailure { log("R31CQ_MORE scroll ${it.message?.take(200)}") }.getOrDefault(false)
        val playGone = bounds("online_detail_play").let { it == null || it.bottom <= 0f }
        check("scrolled_to_more_like_this", reached && playGone, "reached=$reached play=${bounds("online_detail_play")}")
        FirstRun.shot("r31cq_more_a_scrolled")

        rule.onAllNodes(pick)[0].let { n -> if (Edition.isTv) n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else n.performClick() }
        // Opened = the first page's picks are gone and the new page has loaded (its name is in the tree once its top shows).
        val opened = waitOk(60_000) { rule.onAllNodes(pick).fetchSemanticsNodes().isEmpty() && has("online_detail_list") && !has("online_detail_loading") }
        settle(1_500)
        val h = height()
        val play = bounds("online_detail_play")
        val name = rule.onAllNodesWithTag("online_detail_title", true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString()
        log("R31CQ_MORE after opened=$opened play=$play h=$h name=$name opening=${dev.asfakul.yumeiro.online.OnlineSession.opening.value?.name}")
        check("new_title_opened", opened)
        check("opens_at_the_top", play != null && play.top >= 0f && play.bottom <= h, "play=$play h=$h")
        check("its_name_in_view", hasText("Pick 2 $show"))
        FirstRun.shot("r31cq_more_b_new_title")

        val failed = results.filter { !it.second }.map { it.first }
        log("R31CQ_MORE_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("r31c Q item 8 checks failed: $failed", failed.isEmpty())
    }

    private companion object { const val BRIDGE = "yu-r31c-more" }
}
