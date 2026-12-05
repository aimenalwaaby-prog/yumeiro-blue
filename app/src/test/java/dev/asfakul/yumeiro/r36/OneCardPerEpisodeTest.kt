package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSession
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 R1 (#33): "a movie or anime shows many cards of one episode in different languages; let me change the
 * source but show one card". Each run (language or source copy) must hold every episode once, so the page can
 * show one run = one card per episode, with a Source picker for the others.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OneCardPerEpisodeTest {
    private fun detail(eps: List<OnlineEpisode>) = OnlineDetail(
        api = "X", url = "https://x/show", name = "Show", kind = OnlineKind.ANIME, type = "Anime", posterUrl = null, backgroundUrl = null,
        posterHeaders = emptyMap(), plot = null, year = null, tags = emptyList(), durationMin = null, score = null, contentRating = null,
        playData = null, episodes = mapOf("Dub" to eps), seasonNames = emptyMap(), recommendations = emptyList(),
    )
    private fun ep(n: Int, name: String, src: Int) = OnlineEpisode("https://x/e$n-$src", name, null, n, null, null, null)

    @Test fun untaggedCopiesFromOtherSourcesBecomeRuns() {
        // 1, 1, 2, 2, 3, 3: two sources, no language tag.
        val d = detail((1..3).flatMap { listOf(ep(it, "Episode $it", 1), ep(it, "Episode $it", 2)) })
        val l = OnlineSession.labelledEpisodes(d, "Dub")
        assertEquals(6, l.size) // nothing dropped
        val runs = l.mapNotNull { it.second }.distinct()
        assertEquals(listOf("#1", "#2"), runs)
        runs.forEach { r -> assertEquals("run $r", listOf(1, 2, 3), l.filter { it.second == r }.map { it.first.episode }) }
        // "Next" inside the full list stays on the same source.
        assertEquals(listOf(1, 2, 3, 1, 2, 3), OnlineSession.episodesOf(d, "Dub").map { it.episode })
    }

    @Test fun languageRunsEachHoldEveryEpisodeOnce() {
        val d = detail((1..4).map { ep(it, "T $it (Spanish)", 1) } + (1..4).map { ep(it, "T $it (Dub)", 1) })
        val l = OnlineSession.labelledEpisodes(d, "Dub")
        val runs = l.mapNotNull { it.second }.distinct()
        assertEquals(listOf("Dub", "Spanish"), runs)
        runs.forEach { r -> val nums = l.filter { it.second == r }.map { it.first.episode }; assertEquals(nums.distinct(), nums) }
    }

    @Test fun pageShowsPickedThenWatchingThenFirstRun() {
        val runs = listOf("Dub", "Spanish")
        assertEquals("Spanish", OnlineSession.runToShow(runs, "Spanish", "Dub"))
        assertEquals("Spanish", OnlineSession.runToShow(runs, null, "Spanish"))
        assertEquals("Dub", OnlineSession.runToShow(runs, "Gone", null))
        assertEquals(null, OnlineSession.runToShow(emptyList(), null, null))
        assertEquals("Source 2", OnlineSession.runLabel("#2"))
        assertEquals("Spanish", OnlineSession.runLabel("Spanish"))
    }

    @Test fun cleanListHasNoRuns() {
        val d = detail((1..5).map { ep(it, "Episode $it", 1) })
        assertEquals(emptyList<String>(), OnlineSession.labelledEpisodes(d, "Dub").mapNotNull { it.second })
    }
}
