/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r34 item 1 in the real app: Manga and Novel reading history can be deleted.
 *  a: long-press a manga in Continue reading → Remove from history → the unsaved title leaves; the saved one stays
 *     saved but leaves the row.
 *  b: Novels: Clear history (asked first) empties Continue reading; the saved novel stays on the shelf.
 * Log tag YuR34Hist; R34HIST_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR34HistoryDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val readOnly = MangaItem("yuhist", "yuhist://read", "Yu Hist Read Manga", null)
    private val savedRead = MangaItem("yuhist", "yuhist://saved", "Yu Hist Saved Manga", null)
    private val novelRead = NovelItem("yuhist", "Yu Hist Read Novel", "yuhist/read", null)
    private val novelSaved = NovelItem("yuhist", "Yu Hist Saved Novel", "yuhist/saved", null)

    private fun log(s: String) = Log.i("YuR34Hist", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r34_hist_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    @Before fun seed() {
        MangaLibrary.load(ctx)
        MangaLibrary.progress(ctx, readOnly, MangaChapter("yuhist://read/1", "Chapter 1"), 3, finished = false)
        if (MangaLibrary.get(savedRead.providerId, savedRead.url)?.saved != true) MangaLibrary.toggleSaved(ctx, savedRead)
        MangaLibrary.progress(ctx, savedRead, MangaChapter("yuhist://saved/2", "Chapter 2"), 1, finished = true)
        NovelLibrary.ensureLoaded(ctx)
        NovelLibrary.progress(ctx, novelRead, NovelChapter("Chapter 5", "yuhist/read/5", 5.0, null), 4, .3f)
        NovelLibrary.setSaved(ctx, novelSaved, true)
        NovelLibrary.progress(ctx, novelSaved, NovelChapter("Chapter 9", "yuhist/saved/9", 9.0, null), 8, .6f)
    }

    @After fun clean() {
        runCatching { MangaLibrary.remove(ctx, "${readOnly.providerId}|${readOnly.url}") }
        runCatching { MangaLibrary.remove(ctx, "${savedRead.providerId}|${savedRead.url}") }
        runCatching { NovelLibrary.forget(ctx, novelRead.pluginId, novelRead.path) }
        runCatching { NovelLibrary.forget(ctx, novelSaved.pluginId, novelSaved.path) }
    }

    private fun openReading() {
        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_reading") }
        FirstRun.clickTag(rule, "nav_tab_reading"); settle()
        wait("Reading page") { has("reading_library") }
    }

    @Test fun a_removeOneMangaFromHistory() {
        openReading()
        // r36 B3: the history is behind the top-right icon; each row has its own remove button.
        FirstRun.tapVisible(rule, "reading_history_open"); settle()
        wait("manga in History") { hasText("Yu Hist Read Manga") }
        FirstRun.shot("r34_hist_a_sheet")
        val row = rule.onAllNodesWithTag("reading_history_row", true).fetchSemanticsNodes()
            .indexOfFirst { n -> n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == "Yu Hist Read Manga" }
        assertTrue("row of the read-only manga", row >= 0)
        rule.onAllNodesWithTag("reading_history_remove", true)[row].performClick(); settle()
        wait("title left the row") { !hasText("Yu Hist Read Manga") }
        assertNull("unsaved title left the library", MangaLibrary.get(readOnly.providerId, readOnly.url))
        val kept = MangaLibrary.get(savedRead.providerId, savedRead.url)
        assertTrue("other history untouched", kept?.lastChapterUrl == "yuhist://saved/2")
        log("R34HIST_RESULT_A PASS")
    }

    @Test fun b_clearNovelHistory() {
        openReading()
        FirstRun.tapVisible(rule, "reading_tab_novels"); settle()
        wait("Novels tab") { has("reading_novels") }
        FirstRun.tapVisible(rule, "reading_history_open"); settle()
        wait("clear history button") { has("reading_novel_history_clear") }
        FirstRun.tapVisible(rule, "reading_novel_history_clear")
        wait("asks first") { has("reading_novel_history_clear_confirm") }
        FirstRun.shot("r34_hist_b_ask")
        FirstRun.tapVisible(rule, "reading_novel_history_clear_confirm"); settle()
        wait("Continue reading empty") { !has("reading_novel_history_clear") && !hasText("Yu Hist Read Novel") }
        assertNull(NovelLibrary.get(novelRead.pluginId, novelRead.path))
        val s = NovelLibrary.get(novelSaved.pluginId, novelSaved.path)
        assertTrue("saved novel stays saved", s?.saved == true)
        assertEquals(0L, s?.readAt)
        FirstRun.tapVisible(rule, "reading_history_open"); settle()
        wait("saved novel still on the shelf") { hasText("Yu Hist Saved Novel") }
        log("R34HIST_RESULT_B PASS")
    }
}
