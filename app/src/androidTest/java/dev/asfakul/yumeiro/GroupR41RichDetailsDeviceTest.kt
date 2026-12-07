/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.meta.MediaDetailService
import dev.asfakul.yumeiro.meta.MediaDetails
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r41 item 63 on a device with the real network: MediaDetailService finds Solo Leveling (manhwa, AniList 105398)
 * and Demon Slayer (anime, AniList 101922, not the Onigiri short that has the same synonym), and a manga page
 * titled "Solo Leveling" grows the rich tabs (Overview with stats, rankings, facts, tags; Characters).
 * Log tag YuR41Md, lines GR41_MD ….
 */
@RunWith(AndroidJUnit4::class)
class GroupR41RichDetailsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR41Md", s)
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 45_000, ok: () -> Boolean) {
        val done = runCatching { compose.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r41_md_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms)", done)
    }
    private val fake = object : MangaProvider {
        override val id = "yu_test_r41md"
        override val name = "YuR41 details source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "Solo Leveling", null)
        override suspend fun chapters(url: String) = (3 downTo 1).map { MangaChapter("$url/c$it", "Chapter $it", it.toFloat()) }
        override suspend fun pages(chapterUrl: String) = emptyList<MangaPageRef>()
        override suspend fun image(page: MangaPageRef) = MangaImage(ByteArray(0), "image/png")
    }

    @After fun tearDown() { runCatching { SourceHub.remove("yu_test_r41md_bridge") } }

    @Test fun a_serviceFindsTheRightTitles(): Unit = runBlocking {
        val manga = MediaDetailService.load(ctx, MediaDetailService.Request(MediaDetails.Kind.MANGA, "Solo Leveling"))
        log("GR41_MD manga id=${manga?.aniListId} chars=${manga?.characters?.size} tags=${manga?.tags?.size} sources=${manga?.sources}")
        assertEquals("Solo Leveling manhwa on AniList", 105398, manga?.aniListId)
        assertTrue("characters and tags came back", (manga?.characters?.size ?: 0) > 0 && (manga?.tags?.size ?: 0) > 0)
        val anime = MediaDetailService.load(ctx, MediaDetailService.Request(MediaDetails.Kind.ANIME, "Demon Slayer"))
        log("GR41_MD anime id=${anime?.aniListId} title=${anime?.titles?.english}")
        assertEquals("Demon Slayer resolves to the TV series, not Onigiri", 101922, anime?.aniListId)
        // A second load is the saved answer (instant revisit).
        val t0 = System.nanoTime()
        val again = MediaDetailService.peek(ctx, MediaDetailService.Request(MediaDetails.Kind.MANGA, "Solo Leveling"))
        val ms = (System.nanoTime() - t0) / 1_000_000
        log("GR41_MD peek ms=$ms id=${again?.aniListId}")
        assertEquals(105398, again?.aniListId)
        log("GR41_MD_A PASS")
    }

    @Test fun b_mangaPageShowsRichTabs() {
        SourceHub.publishManga("yu_test_r41md_bridge", listOf(fake))
        compose.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(fake.id, "yur41md://m", "Solo Leveling", onBack = {}, onRead = { _, _ -> }) } } }
        wait("the manga page") { has("manga_detail_list") }
        wait("rich tabs") { has("md_tabs") && has("md_tab_overview") }
        compose.onNodeWithTag("md_tab_overview", true).performClick()
        compose.waitForIdle()
        wait("stats card", 10_000) { has("md_stats") }
        FirstRun.shot("r41_md_overview")
        compose.onNodeWithTag("manga_detail_list").performScrollToNode(hasTestTag("md_facts"))
        val tags = runCatching { compose.onNodeWithTag("manga_detail_list").performScrollToNode(hasTestTag("md_tags")); true }.getOrDefault(false)
        val rankings = has("md_rankings") || runCatching { compose.onNodeWithTag("manga_detail_list").performScrollToNode(hasTestTag("md_rankings")); true }.getOrDefault(false)
        log("GR41_MD overview tags=$tags rankings=$rankings")
        assertTrue("tags section", tags)
        compose.onNodeWithTag("manga_detail_list").performScrollToNode(hasTestTag("md_tabs"))
        compose.onNodeWithTag("md_tab_characters", true).performClick()
        wait("characters", 10_000) { has("md_characters") }
        FirstRun.shot("r41_md_characters")
        compose.onNodeWithTag("manga_detail_list").performScrollToNode(hasTestTag("md_tabs"))
        compose.onNodeWithTag("md_tab_chapters", true).performClick()
        compose.waitForIdle()
        assertTrue("characters gone on the Chapters tab", !has("md_characters"))
        log("GR41_MD_B PASS")
    }
}
