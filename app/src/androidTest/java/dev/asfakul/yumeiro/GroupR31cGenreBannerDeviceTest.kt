/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.hub.GenreCatalog
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import dev.asfakul.yumeiro.ui.screens.online.Discover
import dev.asfakul.yumeiro.ui.screens.online.FeedCard
import dev.asfakul.yumeiro.ui.screens.online.GenresScreen
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31c group P (item 6) on a device with the real Discover hub: the genre cards on screen each show a picture of
 * their own (no two genres share one), and a stream banner with a long title draws it on one line, the caption under
 * it on two at most. Log tag YuR31cGenre.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31cGenreBannerDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuR31cGenre", s)
    private val long = "The Remarkably Long Title Of A Stream That Would Wrap Over Three Lines On A Phone Banner Easily"

    @Before fun setUp() {
        HubDiscover.baseForTest = "https://yumeiro-cloud-beta.yumeiro.workers.dev/v1/hub"
        HubDiscover.clearCache()
        Discover.genreArt.clear(); Discover.genreArtUsed.clear()
    }
    @After fun tearDown() { HubDiscover.baseForTest = null; HubDiscover.clearCache() }

    private fun art(kind: GenreCatalog.Kind) = Discover.genreArt.filterKeys { it.startsWith("${kind.name}|") }.filterValues { it.isNotEmpty() }

    @Test fun a_eachGenreWearsItsOwnPicture() {
        val kind = GenreCatalog.Kind.MOVIE
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize().background(LocalMtPalette.current.background)) {
            GenresScreen(kind, onBack = {}, onOpen = {}, onSearch = {})
        } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("genre_card_action", true).fetchSemanticsNodes().isNotEmpty() }
        val shown = { rule.onAllNodesWithTag("genres_grid", true).fetchSemanticsNodes().size }
        assertTrue("genres grid on screen", shown() > 0)
        // Every card on screen asks once; wait until the asks have answered (at least 6 pictures).
        val ok = runCatching { rule.waitUntil(60_000) { art(kind).size >= 6 } }.isSuccess
        rule.waitForIdle(); Thread.sleep(3_000); rule.waitForIdle()
        val got = art(kind)
        log("R31CGENRE a pictures=${got.size} ${got.mapValues { it.value.substringAfterLast('/') }}")
        FirstRun.shot("r31c_genre_a_cards")
        assertTrue("the hub answered for the genre cards (${got.size})", ok)
        val dupes = got.entries.groupBy { it.value }.filterValues { it.size > 1 }.mapValues { e -> e.value.map { it.key } }
        assertTrue("genres share a picture: $dupes", dupes.isEmpty())
        log("R31CGENRE_RESULT_A PASS")
    }

    private fun lines(text: String): List<Int> = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().map { n ->
        val out = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        out.first().lineCount
    }

    @Test fun b_streamBannerTitleOneLine() {
        val item = OnlineItem(long, "https://example.org/x", "Test Source", null, type = "Anime")
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { FeedCard(item, horizontal = false, onClick = {}, onChannel = {}) } } }
        rule.waitForIdle()
        val got = lines(long)
        log("R31CGENRE b lines=$got")
        FirstRun.shot("r31c_genre_b_banner")
        assertEquals("banner title + caption: $got", 2, got.size)
        assertEquals("the title on the banner art is one line", 1, got[0])
        assertTrue("the caption is at most two lines: $got", got[1] in 1..2)
        log("R31CGENRE_RESULT_B PASS")
    }
}
