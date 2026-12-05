/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r31 §8 (group F) in the real app. Saved items are made through the app's own stores before the checks.
 *  a: Library shows a My List shelf and a Reading shelf (covers on a plank); Reading's See all opens the Reading page.
 *  b: the Reading page has Manga and Novels tabs; Novels lists the saved novel; the pick is kept.
 * Log tag YuR31Lib; R31LIB_RESULT_<x> PASS. Shots r31_lib_*.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31LibraryDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val show = OnlineItem("Yu Shelf Show", "yushelf://show", "YuShelfApi", null)
    private val manga = MangaItem("yushelf", "yushelf://manga", "Yu Shelf Manga", null)
    private val novel = NovelItem("yushelf", "Yu Shelf Novel", "yushelf/novel", null)

    private fun readingPrefs() = ctx.getSharedPreferences("reading_page", android.content.Context.MODE_PRIVATE)
    private fun log(s: String) = Log.i("YuR31Lib", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 900) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r31_lib_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }
    private fun selected(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrElse(SemanticsProperties.Selected) { false } == true

    @Before fun seed() {
        OnlineBookmarks.save(ctx, show)
        MangaLibrary.load(ctx)
        if (MangaLibrary.get(manga.providerId, manga.url)?.saved != true) MangaLibrary.toggleSaved(ctx, manga)
        NovelLibrary.ensureLoaded(ctx)
        NovelLibrary.setSaved(ctx, novel, true)
        readingPrefs().edit().putString("tab", "manga").commit()
    }

    @After fun clean() {
        runCatching { OnlineBookmarks.remove(ctx, show.api, show.url) }
        runCatching { MangaLibrary.remove(ctx, "${manga.providerId}|${manga.url}") }
        runCatching { NovelLibrary.forget(ctx, novel.pluginId, novel.path) }
    }

    private fun scrollLibrary(tag: String) {
        runCatching { rule.onNodeWithTag("library_video", true).performScrollToNode(hasTestTag(tag)) }
        settle(400)
    }

    @Test fun a_libraryHasShelves() {
        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_library") }
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("Library page") { has("library_screen_root") }
        scrollLibrary("lib_shelf_mylist")
        wait("My List shelf") { has("lib_shelf_mylist") }
        wait("saved show on the shelf") { hasText("Yu Shelf Show") }
        // r36 B12: Library opens as a vertical grid (#62-12); horizontal shelves keep the plank.
        dev.asfakul.yumeiro.ui.screens.library.ShelfLayout.set(ctx, dev.asfakul.yumeiro.ui.screens.library.ShelfLayout.Page.LIBRARY,
            dev.asfakul.yumeiro.ui.screens.library.ShelfLayout.defaults(dev.asfakul.yumeiro.ui.screens.library.ShelfLayout.Page.LIBRARY)
                .copy(scroll = dev.asfakul.yumeiro.ui.screens.library.ShelfLayout.Scroll.HORIZONTAL))
        settle()
        wait("shelf plank") { has("lib_shelf_mylist_plank") }
        scrollLibrary("lib_shelf_reading")
        wait("Reading shelf") { has("lib_shelf_reading") }
        wait("manga and novel on the Reading shelf") { hasText("Yu Shelf Manga") && hasText("Yu Shelf Novel") }
        FirstRun.shot("r31_lib_a_shelves")
        FirstRun.tapVisible(rule, "lib_shelf_reading_all")
        wait("See all opens Reading") { has("reading_page") && has("reading_tabs") }
        log("R31LIB_RESULT_A PASS")
    }

    @Test fun b_readingHasMangaAndNovelTabs() {
        FirstRun.toTabs(rule)
        wait("bar") { FirstRun.hasNav(rule, "nav_tab_reading") }
        FirstRun.clickTag(rule, "nav_tab_reading"); settle()
        wait("Reading page with tabs") { has("reading_tabs") && has("reading_tab_manga") && has("reading_tab_novels") }
        wait("Manga is picked first") { selected("reading_tab_manga") && has("reading_library") }
        wait("saved manga on the Manga tab") { hasText("Yu Shelf Manga") }
        FirstRun.shot("r31_lib_b_manga")
        FirstRun.tapVisible(rule, "reading_tab_novels"); settle()
        wait("Novels tab") { selected("reading_tab_novels") && has("reading_novels") }
        wait("saved novel on the Novels tab") { hasText("Yu Shelf Novel") }
        FirstRun.shot("r31_lib_b_novels")
        log("R31LIB_RESULT_B PASS")
    }
}
