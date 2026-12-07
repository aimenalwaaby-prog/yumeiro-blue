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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.TitleArt
import dev.asfakul.yumeiro.library.TitleNotes
import dev.asfakul.yumeiro.network.Connectivity
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.download.OfflineMeta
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
import dev.asfakul.yumeiro.ui.components.AppMessageHost
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.screens.library.ShelfLayout
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen
import dev.asfakul.yumeiro.ui.screens.novel.NovelDetailScreen
import dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen
import dev.asfakul.yumeiro.ui.screens.online.playOrSaved
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.isShort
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

/**
 * r39 items 35–42 on a real phone / TV emulator. Network is really turned off (svc wifi / data) where an item is about
 * having no connection.
 *  a item 37: a manga and a novel with downloaded chapters (not saved) stand in the Reading library like saved titles;
 *    Downloads is not a bar link any more (a bar saved with "downloads" drops it).
 *  b items 38 / 39 (manga): offline, a title with one downloaded chapter shows its whole page (description, every chapter);
 *    the downloaded chapter opens, another says "Can't load — connect to the internet".
 *  c items 38 / 39 (novel): the same for a novel (summary, every chapter).
 *  d items 40–42: own poster and banner set for a title (kept on the phone, shown offline); a note written on the page
 *    stays and shows offline.
 *  e items 38 / 39 (video): offline, a downloaded show's page (title, plot, episodes) opens from the stored copy; an
 *    episode not downloaded says to connect.
 *  f item 35: 2 and 5 posters per row in Reading.
 *  g item 36: only real Shorts (YouTube's mark or a /shorts/ link) count as Shorts; a 45 s ordinary video does not.
 * Log tag YuR39Off; a line "R39OFF_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39OfflineDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR39Off", s)

    private val pid = "yu_r39_off_manga"
    private val manga = MangaItem(pid, "yur39off://m", "Yu R39 Offline Manga", null)
    private val chapters = (1..3).map { MangaChapter("yur39off://m/$it", "Yu R39 Ch $it", it.toFloat()) }
    private val plugin = "yu_r39_off_plugin"
    private val novelChapters = (1..3).map { NovelChapter("Yu R39 Novel Ch $it", "/yur39/n/$it", it.toDouble(), null) }
    private val novel = NovelDetails(plugin, "/yur39/n", "Yu R39 Offline Novel", null, "Yu Author", "Ongoing",
        "Yu R39 novel summary kept offline", listOf("Fantasy"), novelChapters)
    private val api = "Yu R39 removed source"
    private val showUrl = "yur39gone://show"

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun count(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size }.getOrDefault(0)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 600) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms)", done)
    }
    private val vertical = SemanticsMatcher("vertical list") { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null && it.config.getOrNull(SemanticsActions.ScrollToIndex) != null }
    /** Brings a row of the (lazy) page into view; rows below the header are not composed until scrolled to. */
    private fun showText(t: String): Boolean = runCatching {
        rule.onAllNodes(vertical).onFirst().performScrollToNode(hasText(t, substring = true)); settle(300); hasText(t)
    }.getOrDefault(false)
    private fun clickText(t: String) { assertTrue("row $t", showText(t)); rule.onAllNodesWithText(t, substring = true).onFirst().performClick(); settle() }
    private fun clickTag(t: String) { wait("tag $t") { has(t) }; rule.onAllNodesWithTag(t, true).onFirst().performClick(); settle() }

    private fun network(on: Boolean) {
        val v = if (on) "enable" else "disable"
        FirstRun.shell("svc wifi $v"); FirstRun.shell("svc data $v")
        FirstRun.shell("cmd connectivity airplane-mode ${if (on) "disable" else "enable"}")
        if (!on && FirstRun.hasEthernet()) {
            // TV emulators keep eth0 up (no root to drop it; same rule as the other offline tests): this case is a
            // manual TV check (MANUAL_TESTS r39), the phone run covers it on a real offline device.
            settle(3_000)
            if (Connectivity.isOnline(ctx)) {
                FirstRun.shell("cmd connectivity airplane-mode disable"); FirstRun.shell("svc wifi enable"); FirstRun.shell("svc data enable")
                org.junit.Assume.assumeTrue("TV emulator keeps Ethernet up; offline case skipped here", false)
            }
        }
        wait("network ${if (on) "on" else "off"}", 30_000) { Connectivity.isOnline(ctx) == on }
        log("network on=$on")
    }
    private fun lastMessage(): String? = AppMessages.current.value?.text

    private fun png(c: Int): ByteArray {
        val b = Bitmap.createBitmap(200, 280, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it); b.recycle() }.toByteArray()
    }

    /** A manga source: online for saving; with [online] false every call fails as with no connection. */
    private fun provider(online: Boolean) = object : MangaProvider {
        override val id = pid
        override val name = "Yu R39 offline source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        private fun net() { if (!online) throw IOException("Unable to resolve host (offline)") }
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false).also { net() }
        override suspend fun details(url: String) = MangaDetails(pid, url, manga.title, null, "Yu Mangaka", "Yu R39 manga description kept offline").also { net() }
        override suspend fun chapters(url: String) = chapters.reversed().also { net() }
        override suspend fun pages(chapterUrl: String): List<MangaPageRef> { net(); return (0 until 2).map { MangaPageRef(it, "$chapterUrl/p$it", "yur39off://img/$it") } }
        override suspend fun image(page: MangaPageRef): MangaImage { net(); return MangaImage(png(Color.RED), "image/png") }
    }

    /** One manga chapter (Ch 1) and one novel chapter (Ch 1) downloaded; neither title saved to the library. */
    private fun seedDownloads() {
        MangaLibrary.load(ctx)
        if (MangaLibrary.get(pid, manga.url)?.saved == true) MangaLibrary.toggleSaved(ctx, manga)
        runBlocking { MangaOffline.save(ctx, provider(online = true), manga, chapters[0]) }
        MangaOfflineBook.save(ctx, runBlocking { provider(true).details(manga.url) }, chapters.reversed())
        runBlocking { NovelOffline.save(ctx, novel, novelChapters[0]) { "<p>Yu R39 saved novel text</p>" } }
    }

    @After fun tearDown() {
        runCatching { network(true) }
        chapters.forEach { runCatching { MangaOffline.delete(ctx, pid, it.url) } }
        runCatching { MangaOfflineBook.delete(ctx, pid, manga.url) }
        runCatching { runBlocking { NovelOffline.deleteBook(ctx, plugin, novel.path) } }
        runCatching { SourceHub.remove("yu_r39_off_bridge") }
        listOf(TitleArt.mangaKey(pid, manga.url), TitleArt.videoKey(api, showUrl)).forEach { k ->
            runCatching { TitleArt.clear(ctx, k, false); TitleArt.clear(ctx, k, true); TitleNotes.set(ctx, k, "") }
        }
        runCatching { OfflineMeta.forget(ctx, api, showUrl) }
    }

    @Test fun a_item37_downloadedTitlesStandInTheReadingLibrary() {
        seedDownloads()
        assertFalse("seed: the manga is not saved", MangaLibrary.get(pid, manga.url)?.saved == true)
        // A bar saved before r39 with Downloads loads without it; Downloads is not offered.
        val navPrefs = ctx.getSharedPreferences("yu_nav", android.content.Context.MODE_PRIVATE)
        val before = navPrefs.getString("shortcuts", null)
        try {
            navPrefs.edit().putString("shortcuts", "downloads,manga").commit()
            NavPrefs.unloadForTests(); NavPrefs.init(ctx)
            assertEquals(listOf(NavPrefs.Shortcut.MANGA), NavPrefs.config.value.shortcuts)
            assertTrue(NavPrefs.Shortcut.offered().none { it.id == "downloads" })
        } finally {
            navPrefs.edit().apply { if (before == null) remove("shortcuts") else putString("shortcuts", before) }.commit()
            NavPrefs.unloadForTests(); NavPrefs.init(ctx)
        }

        rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        wait("downloaded manga on the Reading shelf") { hasText(manga.title) }
        FirstRun.shot("r39_off_a_manga")
        clickTag("reading_tab_novels")
        wait("downloaded novel on the Novels shelf") { hasText(novel.name) }
        FirstRun.shot("r39_off_a_novel")
        log("R39OFF_RESULT_A PASS")
    }

    @Test fun b_items38_39_mangaOfflineShowsTheWholePage() {
        seedDownloads()
        SourceHub.publishManga("yu_r39_off_bridge", listOf(provider(online = false)))
        network(false)
        val opened = ArrayList<String>()
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(pid, manga.url, manga.title, onBack = {}, onRead = { _, ch -> opened += ch.url }); AppMessageHost() } } }
        wait("description shown offline", 30_000) { hasText("Yu R39 manga description kept offline") }
        chapters.forEach { c -> assertTrue("${c.name} listed offline", showText(c.name)) }
        FirstRun.shot("r39_off_b_manga")
        AppMessages.current.value?.let { AppMessages.dismiss(it.id) }
        clickText("Yu R39 Ch 2")
        wait("not downloaded: says to connect") { lastMessage()?.contains("connect to the internet") == true }
        assertTrue("a chapter that isn't downloaded opened: $opened", opened.isEmpty())
        FirstRun.shot("r39_off_b_cant_load")
        clickText("Yu R39 Ch 1")
        wait("downloaded chapter opens") { opened == listOf(chapters[0].url) }
        log("R39OFF_RESULT_B PASS")
    }

    @Test fun c_items38_39_novelOfflineShowsTheWholePage() {
        seedDownloads()
        network(false)
        val opened = ArrayList<String>()
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { NovelDetailScreen(plugin, novel.path, novel.name, null, onBack = {}, onRead = { _, ch -> opened += ch.path }); AppMessageHost() } } }
        wait("summary shown offline", 40_000) { hasText("Yu R39 novel summary kept offline") }
        novelChapters.forEach { c -> assertTrue("${c.name} listed offline", showText(c.name)) }
        FirstRun.shot("r39_off_c_novel")
        AppMessages.current.value?.let { AppMessages.dismiss(it.id) }
        clickText("Yu R39 Novel Ch 3")
        wait("not downloaded: says to connect") { lastMessage()?.contains("connect to the internet") == true }
        assertTrue("a chapter that isn't downloaded opened: $opened", opened.isEmpty())
        clickText("Yu R39 Novel Ch 1")
        wait("downloaded chapter opens") { opened == listOf(novelChapters[0].path) }
        log("R39OFF_RESULT_C PASS")
    }

    @Test fun d_items40_42_ownPosterBannerAndNoteOffline() {
        seedDownloads()
        val key = TitleArt.mangaKey(pid, manga.url)
        val poster = File(ctx.cacheDir, "yu_r39_poster.png").apply { writeBytes(png(Color.BLUE)) }
        val banner = File(ctx.cacheDir, "yu_r39_banner.png").apply { writeBytes(png(Color.GREEN)) }
        assertTrue("poster kept", runBlocking { TitleArt.set(ctx, key, false, Uri.fromFile(poster)) })
        assertTrue("banner kept", runBlocking { TitleArt.set(ctx, key, true, Uri.fromFile(banner)) })
        assertFalse("a file that is not a picture is refused", runBlocking {
            TitleArt.set(ctx, key, false, Uri.fromFile(File(ctx.cacheDir, "yu_r39_not.png").apply { writeText("not an image") }))
        })
        assertTrue(TitleArt.has(ctx, key, false) && TitleArt.has(ctx, key, true))
        SourceHub.publishManga("yu_r39_off_bridge", listOf(provider(online = false)))
        network(false)
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(pid, manga.url, manga.title, onBack = {}, onRead = { _, _ -> }) } } }
        wait("own banner on the page offline", 30_000) { has("title_custom_banner") }
        assertTrue("poster & banner button", has("title_art_button"))
        clickTag("title_art_button")
        wait("poster & banner sheet") { has("title_art_sheet") }
        FirstRun.shot("r39_off_d_art_sheet")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); settle()
        wait("sheet closed") { !has("title_art_sheet") }
        // Note: written offline, kept, shown.
        showText("Add a note"); clickTag("title_note")
        wait("note editor") { has("title_note_field") }
        rule.onAllNodesWithTag("title_note_field", true).onFirst().performTextInput("Yu R39 my note")
        settle(300)
        clickTag("title_note_save")
        wait("note shown") { has("title_note_text") && hasText("Yu R39 my note") }
        assertEquals("Yu R39 my note", TitleNotes.get(ctx, key))
        FirstRun.shot("r39_off_d_note")
        log("R39OFF_RESULT_D PASS")
    }

    @Test fun e_items38_39_videoOfflineOpensTheStoredPage() {
        val eps = (1..4).map { OnlineEpisode("yur39gone://ep/$it", "Yu R39 Episode $it", 1, it, null, "Episode $it plot", 24) }
        val d = OnlineDetail(api, showUrl, "Yu R39 Offline Show", OnlineKind.SERIES, "Anime", null, null, emptyMap(),
            "Yu R39 show plot kept offline", 2026, listOf("Action"), 24, 8.1, null, null, mapOf("" to eps), emptyMap(), emptyList())
        OfflineMeta.save(ctx, d)
        wait("stored page") { OfflineMeta.snapshot(api, showUrl) != null }
        TitleNotes.set(ctx, TitleArt.videoKey(api, showUrl), "Yu R39 show note")
        network(false)
        rule.setContent {
            MTPlayerTheme {
                val scope = rememberCoroutineScope()
                Box(Modifier.fillMaxSize()) {
                    OnlineDetailScreen(api, showUrl, onBack = {}, onOpenTitle = {}, onOpenExtensions = {}, onPlayVideo = {})
                    AppMessageHost()
                }
                androidx.compose.runtime.LaunchedEffect(Unit) { probe = { playOrSaved(ctx, scope, d, "", 2, {}) } }
            }
        }
        wait("title offline", 40_000) { hasText("Yu R39 Offline Show") }
        assertTrue("plot offline", hasText("Yu R39 show plot kept offline"))
        assertTrue("note offline", showText("Yu R39 show note"))
        FirstRun.shot("r39_off_e_video")
        AppMessages.current.value?.let { AppMessages.dismiss(it.id) }
        rule.runOnIdle { probe?.invoke() }
        wait("episode not downloaded: says to connect") { lastMessage()?.contains("connect to the internet") == true }
        log("R39OFF_RESULT_E PASS")
    }
    private var probe: (() -> Unit)? = null

    @Test fun f_item35_twoAndFivePerRow() {
        assertEquals(listOf(2, 3, 4, 5), ShelfLayout.COLUMNS)
        ctx.getSharedPreferences("shelf_layout", android.content.Context.MODE_PRIVATE).edit().clear().commit(); ShelfLayout.resetForTests()
        MangaLibrary.load(ctx)
        val seeded = (1..10).map { MangaItem(pid, "yur39off://row/$it", "Yu R39 Row $it", null) }
        seeded.forEach { if (MangaLibrary.get(it.providerId, it.url)?.saved != true) MangaLibrary.toggleSaved(ctx, it) }
        try {
            rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
            wait("covers") { count("reading_manga_cover") > 0 }
            val wide = ctx.resources.configuration.screenWidthDp - 32 >= 600
            fun firstRow(): Int {
                val tops = rule.onAllNodesWithTag("reading_manga_cover", true).fetchSemanticsNodes().map { it.boundsInRoot.top }
                return tops.count { kotlin.math.abs(it - tops.first()) < 1f }
            }
            for (c in listOf(2, 5)) {
                clickTag("shelf_layout_open"); clickTag("shelf_cols_$c"); settle(800)
                val want = if (wide) c * 2 else c
                wait("$want per row") { firstRow() == want }
                FirstRun.shot("r39_off_f_cols_$c")
            }
            assertEquals(5, ShelfLayout.state(ShelfLayout.Page.READING).value.columns)
        } finally {
            seeded.forEach { if (MangaLibrary.get(it.providerId, it.url)?.saved == true) MangaLibrary.toggleSaved(ctx, it) }
            ctx.getSharedPreferences("shelf_layout", android.content.Context.MODE_PRIVATE).edit().clear().commit(); ShelfLayout.resetForTests()
        }
        log("R39OFF_RESULT_F PASS")
    }

    @Test fun g_item36_onlyRealShortsAreShorts() {
        fun v(sec: Long, vertical: Boolean = false, url: String = "https://www.youtube.com/watch?v=abcdefghijk") =
            YtItem("abcdefghijk", url, "t", "c", durationSec = sec, vertical = vertical)
        assertTrue("Shorts follow YouTube's own mark by default", dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.SHORTS_VERTICAL))
        assertFalse("a 45 s ordinary video is not a Short", v(45).isShort())
        assertFalse("a 20 min video is not a Short", v(1200).isShort())
        assertTrue("YouTube's Short mark", v(150, vertical = true).isShort())
        assertTrue("a /shorts/ link", v(30, url = "https://www.youtube.com/shorts/abcdefghijk").isShort())
        log("R39OFF_RESULT_G PASS")
    }
}
