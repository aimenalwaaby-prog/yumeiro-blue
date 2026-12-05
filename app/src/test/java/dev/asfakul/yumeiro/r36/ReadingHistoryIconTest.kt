/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 B3 (#62-3): Reading › Manga and Novels keep Continuing / History behind a top-right icon (not a row on the
 * shelf), and a title can be removed from that history.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ReadingHistoryIconTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performClick(); rule.waitForIdle() }

    @Before fun seed() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        MangaLibrary.unloadForTests(); java.io.File(ctx.filesDir, "manga/library.json").delete(); MangaLibrary.load(ctx)
        NovelLibrary.resetForTests(); java.io.File(ctx.filesDir, NovelLibrary.FILE).delete(); NovelLibrary.ensureLoaded(ctx)
        MangaLibrary.progress(ctx, MangaItem("yu_m", "yum://a", "Manga A", null), MangaChapter("yum://a/1", "Ch 1"), 2, false)
        MangaLibrary.progress(ctx, MangaItem("yu_m", "yum://b", "Manga B", null), MangaChapter("yum://b/1", "Ch 1"), 2, false)
        NovelLibrary.progress(ctx, NovelItem("yu_n", "Novel A", "yun://a", null), NovelChapter("One", "yun://a/1", 1.0, null), 0, 0.3f)
        rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        rule.waitForIdle()
    }

    @Test fun mangaHistoryIsBehindTheIconAndRemovable() {
        assertFalse("no Continue reading row on the shelf", has("reading_continue_row"))
        assertTrue("top-right history icon", has("reading_history_open"))
        click("reading_history_open")
        assertTrue(has("reading_history_page"))
        assertTrue("both titles listed", count("reading_history_row") == 2)
        click("reading_history_remove")
        assertTrue("one title removed", count("reading_history_row") == 1)
        assertTrue(MangaLibrary.history().size == 1)
    }

    @Test fun novelHistoryIsBehindTheIconAndRemovable() {
        click("reading_tab_novels")
        assertFalse(has("reading_continue_row"))
        click("reading_history_open")
        assertTrue(count("reading_history_row") == 1)
        click("reading_history_remove")
        assertTrue(count("reading_history_row") == 0)
        assertTrue(NovelLibrary.history().isEmpty())
    }
}
