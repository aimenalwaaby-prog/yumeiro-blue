/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.ActorRole
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.addMalId
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.NextAiring
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.ShowStatus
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith

/**
 * R28 item 47 (owner: "the page and the stream details aren't in sync … Yumeiro can't show all stream details …
 * add production house details if they exist"). A real CloudStream extension (in the app's own engine) answers
 * a title after 3 s with every field the library has: other names, status, next episode, logo, ids, voice
 * actors, episode dates and scores, 20 genres, 40 recommendations. The test opens it the way a feed card does
 * and checks, on the screen:
 *  - sync: while loading, the hero already shows the card's name where the loaded page shows it (same place);
 *  - status, next episode, other names, the "Listed on" sites and the voice actor are shown;
 *  - the Production row shows the studio (AniList answer replaced by a local one; no network);
 *  - episode rows show the air date and score; all 20 genres and 40 recommendations are kept.
 * Log tag YuR28Details, lines `GR28_DETAILS <check> PASS|FAIL`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28StreamDetailsDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val hang = HangDumpRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val tag = System.nanoTime().toString().takeLast(6)
    private val show = "Yu Rich Show $tag"
    private val api = "YuRich $tag"
    private val base = "https://rich$tag.invalid"
    private val url = "$base/title/1"
    private fun log(s: String) = Log.i("YuR28Details", s)
    private val results = mutableListOf<Pair<String, Boolean>>()
    private fun check(name: String, ok: Boolean, info: String = "") { results += name to ok; log("GR28_DETAILS $name ${if (ok) "PASS" else "FAIL"} $info") }

    class Rich(override var name: String, override var mainUrl: String, private val show: String, private val waitMs: Long) : MainAPI() {
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse {
            delay(waitMs)
            val now = System.currentTimeMillis()
            return newAnimeLoadResponse(show, url, TvType.Anime) {
                engName = "$show English"; japName = "ユーリッチ"; synonyms = listOf("YRS")
                showStatus = ShowStatus.Ongoing
                nextAiring = NextAiring(episode = 4, unixTime = now / 1000 + 2 * 86_400 + 3_600, season = 1)
                plot = "A rich test title."
                year = 2026
                tags = (1..20).map { "Genre $it" }
                addEpisodes(DubStatus.Subbed, (1..3).map { n ->
                    newEpisode("$mainUrl/e$n", { name = "Ep $n"; episode = n; season = 1; date = now - (4 - n) * 7 * 86_400_000L; score = Score.from10(8.7) }, false)
                })
                actors = listOf(ActorData(Actor("Yu Hero $show"), ActorRole.Main, voiceActor = Actor("Yu Voice $show")))
                recommendations = (1..40).map { n -> newAnimeSearchResponse("Rec $n $show", "$mainUrl/rec/$n", TvType.Anime) }
                addMalId(990_001); addAniListId(990_001)
            }
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    @After fun tearDown() { SourceHub.remove(BRIDGE) }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String, sub: Boolean = true) = rule.onAllNodesWithText(t, substring = sub, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun scrollTo(tagName: String) = runCatching { rule.onNodeWithTag("online_detail_list").performScrollToNode(hasTestTag(tagName)); rule.waitForIdle(); true }.getOrDefault(false)
    private fun scrollToText(t: String) = runCatching { rule.onNodeWithTag("online_detail_list").performScrollToNode(hasText(t, substring = true)); rule.waitForIdle(); true }.getOrDefault(false)
    /** r31 §9 (group G): About, Production, Cast and the episodes are tabs; open one (no-op on a page without tabs). */
    private fun tab(id: String) { if (scrollTo("online_detail_tabs")) runCatching { FirstRun.tapVisible(rule, "online_tab_$id", 10_000) }; rule.waitForIdle() }
    private fun titleTop(): Float? = rule.onAllNodesWithTag("online_detail_title", true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.let { it.top + it.left / 10_000f }

    /** The AniList answer TitleFacts reads, replaced with a local one when the hook exists (fail-before: it doesn't). */
    private fun fakeStudios() = runCatching {
        val f = Class.forName("dev.asfakul.yumeiro.online.meta.TitleFacts").getDeclaredField("aniList").apply { isAccessible = true }
        val fn: suspend (String, JSONObject) -> JSONObject? = { _, _ ->
            JSONObject("""{"Media":{"studios":{"edges":[{"isMain":true,"node":{"name":"Yu Studio $tag","isAnimationStudio":true}},{"isMain":false,"node":{"name":"Yu Producer $tag","isAnimationStudio":false}}]}}}""")
        }
        f.set(null, fn); true
    }.getOrDefault(false)

    @Test fun titlePageShowsEveryDetailInSync() {
        log("GR28_DETAILS hook=${fakeStudios()}")
        FirstRun.toTabs(rule)
        // What the engine keeps (no UI): all 20 genres and 40 recommendations.
        val mapped = runBlocking { Rich(api, base, show, 0).let { a -> OnlineRepository.map(a, a.load(url)) } }
        check("tags_kept", mapped.tags.size == 20, "n=${mapped.tags.size}")
        check("recs_kept", mapped.recommendations.size == 40, "n=${mapped.recommendations.size}")

        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Rich(api, base, show, 3_000)))
        OnlineRepository.clearCaches()
        // As a feed card does: the card is the page's preview, then the page opens.
        OnlineRepository.previews["$api|$url"] = OnlineItem(show, url, api, null, type = "Anime", year = 2026)
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(url, api, show) }
        rule.waitUntil(20_000) { has("online_detail_loading") || has("online_detail_play") || has("online_detail_list") }
        val loadingTop = if (has("online_detail_loading")) titleTop() else null
        FirstRun.shot("details_loading")
        rule.waitUntil(60_000) { has("online_detail_list") || has("online_detail_error") || has("online_detail_missing") }
        rule.waitForIdle()
        val readyTop = titleTop()
        FirstRun.shot("details_ready")
        check("hero_sync", loadingTop != null && readyTop != null && kotlin.math.abs(loadingTop - readyTop) < 3f, "loading=$loadingTop ready=$readyTop")
        check("status", has("online_detail_status") && hasText("Ongoing", false))
        check("next_airing", has("online_detail_next_airing") && hasText("S1E4"))
        check("alt_titles", has("online_detail_alt_titles") && hasText("$show English"))
        tab("details")
        scrollTo("online_detail_about")
        FirstRun.shot("details_about")
        check("about_listed_on", hasText("MyAnimeList") && hasText("AniList"))
        // The Production tab appears when the studios arrive.
        runCatching { rule.waitUntil(20_000) { has("online_tab_production") || has("online_detail_production") } }
        if (has("online_tab_production")) tab("production")
        val prod = runCatching { rule.waitUntil(20_000) { scrollTo("online_detail_production") && hasText("Yu Studio $tag") }; true }.getOrDefault(false)
        FirstRun.shot("details_production")
        check("production", prod)
        tab("cast")
        scrollTo("online_detail_cast")
        check("voice_actor", hasText("Yu Voice $show"))
        // The score and date show on the list rows, not on the number tiles the page starts with. The layout
        // button says what it switches to ("Show as list" on tiles), so tap it once only when it offers the list
        // (runs 46328012858 / 46331594200 / 46333687540 toggled it blindly and ended on tiles).
        fun desc(t: String) = rule.onAllNodesWithContentDescription(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        tab("episodes")
        scrollTo("online_episode_layout")
        if (desc("Show as list")) {
            runCatching { FirstRun.tapVisible(rule, "online_episode_layout") }
            runCatching { rule.waitUntil(5_000) { desc("Show as grid") } }
            rule.waitForIdle()
        }
        if (!scrollTo("online_episode")) scrollToText("Ep 1")
        FirstRun.shot("details_episodes")
        check("episode_score_date", hasText("★ 8.7"))
        val failed = results.filter { !it.second }.map { it.first }
        log("GR28_DETAILS_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("item 47 checks failed: $failed", failed.isEmpty())
    }

    private companion object { const val BRIDGE = "yu-r28-stream-details" }
}
