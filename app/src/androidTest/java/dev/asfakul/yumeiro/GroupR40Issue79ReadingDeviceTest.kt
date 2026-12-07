/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.TitleArt
import dev.asfakul.yumeiro.network.Connectivity
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.manga.MangaOfflineBook
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import dev.asfakul.yumeiro.sources.reading.ReadingBackfill
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen
import dev.asfakul.yumeiro.ui.screens.novel.NovelDetailScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Issue #79 (reading and posters) on a real phone / TV emulator. The network is really turned off (svc wifi / data)
 * where a case is about having no connection.
 *  a item 46: a chapter downloaded with NO kept page (as from an older version): opening Reading online keeps the page
 *    in the background; then, offline, the title shows its description and every chapter.
 *  b item 46: an extension that answers an empty page (it hides its network error): the kept description and the
 *    chapter list stay.
 *  c item 47 (manga): saved chapters carry the downloaded mark; "Downloaded · 1" shows only them; off shows all again.
 *  d item 47 (novel): the same filter on a novel, offline.
 *  e item 48: an own poster is the first picture drawn (the source's poster is never shown first).
 *  f item 48: offline, a web poster that isn't in the image cache falls back at once (no lasting loading shimmer).
 * Log tag YuR40; a line "R40_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR40Issue79ReadingDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR40", s)

    private val pid = "yu_r40_manga"
    private val bridge = "yu_r40_bridge"
    private val manga = MangaItem(pid, "yur40://m", "Yu R40 Manga", null)
    private val chapters = (1..3).map { MangaChapter("yur40://m/$it", "Yu R40 Ch $it", it.toFloat()) }
    private val description = "Yu R40 description from the source"
    private val plugin = "yu_r40_plugin"
    private val novelChapters = (1..3).map { NovelChapter("Yu R40 Novel Ch $it", "/yur40/n/$it", it.toDouble(), null) }
    private val novel = NovelDetails(plugin, "/yur40/n", "Yu R40 Novel", null, "Yu Author", "Ongoing", "Yu R40 novel summary", listOf("Fantasy"), novelChapters)

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 600) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        if (!done) FirstRun.shot("r40_fail_${what.take(30).replace(' ', '_')}")
        assertTrue("$what (after ${ms}ms)", done)
    }
    private val vertical = SemanticsMatcher("vertical list") { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null && it.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
    private fun showText(t: String): Boolean = runCatching {
        rule.onAllNodes(vertical).onFirst().performScrollToNode(hasText(t, substring = true)); settle(300); hasText(t)
    }.getOrDefault(false)
    private fun clickTag(t: String) { wait("tag $t") { has(t) }; rule.onAllNodesWithTag(t, true).onFirst().performClick(); settle() }

    private fun network(on: Boolean) {
        val v = if (on) "enable" else "disable"
        FirstRun.shell("svc wifi $v"); FirstRun.shell("svc data $v")
        FirstRun.shell("cmd connectivity airplane-mode ${if (on) "disable" else "enable"}")
        if (!on && FirstRun.hasEthernet()) {
            // TV emulators keep eth0 up (no root to drop it): the offline case is covered by the phone run.
            settle(3_000)
            if (Connectivity.isOnline(ctx)) {
                FirstRun.shell("cmd connectivity airplane-mode disable"); FirstRun.shell("svc wifi enable"); FirstRun.shell("svc data enable")
                org.junit.Assume.assumeTrue("TV emulator keeps Ethernet up; offline case skipped here", false)
            }
        }
        wait("network ${if (on) "on" else "off"}", 30_000) { Connectivity.isOnline(ctx) == on }
        log("network on=$on")
    }

    private fun png(c: Int): ByteArray {
        val b = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it); b.recycle() }.toByteArray()
    }

    /**
     * A manga source. [online] false: every call fails as with no connection. [empty] true: it answers but with an
     * empty page and no chapters (an extension that swallows its network error).
     */
    private fun provider(online: Boolean, empty: Boolean = false) = object : MangaProvider {
        override val id = pid
        override val name = "Yu R40 source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        private fun net() { if (!online) throw IOException("Unable to resolve host (offline)") }
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun details(url: String) = (if (empty) MangaDetails(pid, url, "", null) else MangaDetails(pid, url, manga.title, null, "Yu Mangaka", description, listOf("Action"), "Ongoing")).also { net() }
        override suspend fun chapters(url: String) = (if (empty) emptyList() else chapters.reversed()).also { net() }
        override suspend fun pages(chapterUrl: String): List<MangaPageRef> { net(); return (0 until 2).map { MangaPageRef(it, "$chapterUrl/p$it", "yur40://img/$it") } }
        override suspend fun image(page: MangaPageRef): MangaImage { net(); return MangaImage(png(Color.RED), "image/png") }
    }

    /** Chapter 1 downloaded the real way (pages saved); the title page is NOT kept, as with an older version. */
    private fun downloadChapterOne() {
        MangaLibrary.load(ctx)
        runCatching { MangaOfflineBook.delete(ctx, pid, manga.url) }
        runBlocking { MangaOffline.save(ctx, provider(online = true), manga, chapters[0]) }
        assertTrue("chapter 1 saved", MangaOffline.list(ctx).any { it.providerId == pid && it.chapterUrl == chapters[0].url })
    }

    @After fun tearDown() {
        runCatching { network(true) }
        chapters.forEach { runCatching { MangaOffline.delete(ctx, pid, it.url) } }
        runCatching { MangaOfflineBook.delete(ctx, pid, manga.url) }
        runCatching { runBlocking { NovelOffline.deleteBook(ctx, plugin, novel.path) } }
        runCatching { SourceHub.remove(bridge) }
        runCatching { TitleArt.clear(ctx, TitleArt.videoKey("Yu R40 api", "yur40://show"), false) }
    }

    @Test fun a_item46_oldDownloadGetsItsPageAndShowsItOffline() {
        downloadChapterOne()
        assertEquals("no kept page before (older version)", null, MangaOfflineBook.get(ctx, pid, manga.url))
        SourceHub.publishManga(bridge, listOf(provider(online = true)))
        ReadingBackfill.resetForTests()
        // One content for the whole case (a test rule sets content once): Reading first, then the title's page.
        val onTitle = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) {
            if (!onTitle.value) ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null)
            else MangaDetailScreen(pid, manga.url, manga.title, onBack = {}, onRead = { _, _ -> })
        } } }
        wait("the page is kept in the background", 30_000) { MangaOfflineBook.get(ctx, pid, manga.url)?.let { it.chapters.size == 3 && it.details.description == description } == true }
        log("kept: ${MangaOfflineBook.get(ctx, pid, manga.url)?.chapters?.size} chapters")
        SourceHub.publishManga(bridge, listOf(provider(online = false)))
        network(false)
        rule.runOnIdle { onTitle.value = true }
        wait("description offline", 30_000) { hasText(description) }
        assertTrue("chapter count offline", showText(ctx.getString(R.string.chapters_2, 3)))
        chapters.forEach { c -> assertTrue("${c.name} listed offline", showText(c.name)) }
        FirstRun.shot("r40_a_manga_offline_full_page")
        log("R40_RESULT_A PASS")
    }

    @Test fun b_item46_emptyAnswerKeepsTheKeptPage() {
        downloadChapterOne()
        MangaOfflineBook.save(ctx, runBlocking { provider(true).details(manga.url) }, chapters.reversed())
        SourceHub.publishManga(bridge, listOf(provider(online = true, empty = true)))
        assertTrue("online for this case", Connectivity.isOnline(ctx))
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(pid, manga.url, manga.title, onBack = {}, onRead = { _, _ -> }) } } }
        settle(3_000) // the empty answer has arrived
        wait("kept description stays", 20_000) { hasText(description) }
        chapters.forEach { c -> assertTrue("${c.name} stays", showText(c.name)) }
        assertEquals("the kept page is not wiped", description, MangaOfflineBook.get(ctx, pid, manga.url)?.details?.description)
        FirstRun.shot("r40_b_empty_answer_keeps_page")
        log("R40_RESULT_B PASS")
    }

    @Test fun c_item47_mangaDownloadedMarkAndFilter() {
        downloadChapterOne()
        SourceHub.publishManga(bridge, listOf(provider(online = true)))
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(pid, manga.url, manga.title, onBack = {}, onRead = { _, _ -> }) } } }
        wait("chapters listed", 30_000) { showText("Yu R40 Ch 3") }
        val savedMark = ctx.getString(R.string.saved_on_this_device_tap_to)
        assertTrue("downloaded mark on the saved chapter", showText("Yu R40 Ch 1") &&
            rule.onAllNodesWithContentDescription(savedMark, useUnmergedTree = true).fetchSemanticsNodes().size == 1)
        assertTrue("filter chip", has("manga_filter_downloaded") && hasText(ctx.getString(R.string.ym_downloaded) + " · 1"))
        FirstRun.shot("r40_c_manga_all")
        clickTag("manga_filter_downloaded")
        wait("only the downloaded chapter") { hasText("Yu R40 Ch 1") && !hasText("Yu R40 Ch 2") && !hasText("Yu R40 Ch 3") }
        FirstRun.shot("r40_c_manga_downloaded_only")
        clickTag("manga_filter_downloaded")
        wait("all chapters again") { showText("Yu R40 Ch 2") && showText("Yu R40 Ch 3") }
        log("R40_RESULT_C PASS")
    }

    @Test fun d_item47_novelDownloadedFilterOffline() {
        runBlocking { NovelOffline.save(ctx, novel, novelChapters[0]) { "<p>Yu R40 saved novel text</p>" } }
        network(false)
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { NovelDetailScreen(plugin, novel.path, novel.name, null, onBack = {}, onRead = { _, _ -> }) } } }
        wait("summary offline", 40_000) { hasText("Yu R40 novel summary") }
        assertTrue("chip", showText(ctx.getString(R.string.ym_downloaded) + " · 1"))
        clickTag("novel_filter_downloaded")
        wait("only the downloaded chapter") { hasText("Yu R40 Novel Ch 1") && !hasText("Yu R40 Novel Ch 2") && !hasText("Yu R40 Novel Ch 3") }
        FirstRun.shot("r40_d_novel_downloaded_only")
        log("R40_RESULT_D PASS")
    }

    @Test fun e_item48_ownPosterIsTheFirstPictureDrawn() {
        val key = TitleArt.videoKey("Yu R40 api", "yur40://show")
        val pic = File(ctx.cacheDir, "yu_r40_poster.png").apply { writeBytes(png(Color.BLUE)) }
        assertTrue("own poster kept", runBlocking { TitleArt.set(ctx, key, false, Uri.fromFile(pic)) })
        TitleArt.warm(ctx)
        val source = "https://yu-r40.invalid/source-poster.jpg"
        val seen = CopyOnWriteArrayList<String?>()
        rule.setContent {
            MTPlayerTheme {
                val shown = dev.asfakul.yumeiro.ui.components.rememberTitleArt(key, banner = false, fallback = source)
                seen += shown
                Box(Modifier.size(120.dp, 170.dp)) { dev.asfakul.yumeiro.ui.screens.library.TitlePoster("Yu R40 api", "yur40://show", source, emptyMap(), local = false) }
            }
        }
        settle(1_500)
        log("pictures drawn: $seen")
        assertTrue("first picture is the own one: $seen", seen.firstOrNull()?.startsWith("file:") == true)
        assertFalse("the source's poster never shows first: $seen", seen.any { it == source })
        log("R40_RESULT_E PASS")
    }

    @Test fun f_item48_offlinePosterFallsBackAtOnce() {
        network(false)
        rule.setContent { MTPlayerTheme { Box(Modifier.size(120.dp, 170.dp)) {
            dev.asfakul.yumeiro.ui.screens.online.PosterImage("https://yu-r40-uncached.invalid/p-${System.nanoTime()}.jpg", emptyMap(), Modifier.fillMaxSize())
        } } }
        val t0 = SystemClock.uptimeMillis()
        wait("fallback instead of a lasting shimmer", 3_000) { has(dev.asfakul.yumeiro.ui.screens.online.PosterImageMode.FALLBACK_TAG) && !has(dev.asfakul.yumeiro.ui.screens.online.PosterImageMode.LOADING_TAG) }
        log("offline poster settled in ${SystemClock.uptimeMillis() - t0} ms")
        FirstRun.shot("r40_f_offline_poster")
        log("R40_RESULT_F PASS")
    }
}
