/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.ui.screens.library.LibraryScreen
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.screens.library.ShelfLayout
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 B4 / B6 / B12 (#62): Library is split into Video and Music tabs (like Reading's Manga / Novels), and both
 * Library and Reading share one layout sheet: 3 or 4 posters per row, standard / compact / poster-only cards,
 * vertical grid or horizontal shelves. Each page keeps its own pick.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LibraryLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performClick(); rule.waitForIdle() }

    /** Cards on the first grid row: the ones whose top equals the first card's top. */
    private fun firstRow(tag: String): Int {
        val tops = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().map { it.boundsInRoot.top }
        return tops.count { kotlin.math.abs(it - tops.first()) < 1f }
    }

    @Before fun seed() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        ctx.getSharedPreferences("shelf_layout", Context.MODE_PRIVATE).edit().clear().commit(); ShelfLayout.resetForTests()
        MangaLibrary.unloadForTests(); java.io.File(ctx.filesDir, "manga/library.json").delete(); MangaLibrary.load(ctx)
        for (i in 1..6) MangaLibrary.toggleSaved(ctx, MangaItem("yu_m", "yum://$i", "Manga $i", null))
        dev.asfakul.yumeiro.online.OnlineBookmarks.unloadForTests(); java.io.File(ctx.filesDir, "online_bookmarks.json").delete()
        dev.asfakul.yumeiro.online.OnlineBookmarks.save(ctx, dev.asfakul.yumeiro.online.OnlineItem("Show 1", "yu://s1", "Api", null))
        dev.asfakul.yumeiro.library.LibraryCategories.Store.resetForTests()
    }

    @Test fun specRoundTripsAndFallsBack() {
        val s = ShelfLayout.Spec(4, ShelfLayout.Card.POSTER, ShelfLayout.Scroll.VERTICAL)
        assertEquals(s, ShelfLayout.decode(ShelfLayout.Page.LIBRARY, ShelfLayout.encode(s)))
        assertEquals("#62-12 downward scroll by default", ShelfLayout.Scroll.VERTICAL, ShelfLayout.defaults(ShelfLayout.Page.LIBRARY).scroll)
        assertEquals(ShelfLayout.Scroll.VERTICAL, ShelfLayout.defaults(ShelfLayout.Page.READING).scroll)
        assertEquals("only 3 or 4 per row", 3, ShelfLayout.decode(ShelfLayout.Page.READING, "c=9;k=nope").columns)
    }

    @Test fun readingPostersPerRowCardStyleAndScroll() {
        rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        rule.waitForIdle()
        assertEquals("3 per row by default", 3, firstRow("reading_manga_cover"))
        click("shelf_layout_open"); click("shelf_cols_4")
        assertEquals("4 per row", 4, firstRow("reading_manga_cover"))
        click("shelf_layout_open"); click("shelf_card_poster")
        assertTrue("poster only: no title text", rule.onAllNodesWithText("Manga 1").fetchSemanticsNodes().isEmpty())
        click("shelf_layout_open"); click("shelf_scroll_horizontal")
        assertTrue("horizontal shelves", has("sv_fresh"))
        assertEquals(ShelfLayout.Spec(4, ShelfLayout.Card.POSTER, ShelfLayout.Scroll.HORIZONTAL), ShelfLayout.decode(ShelfLayout.Page.READING, ctx.getSharedPreferences("shelf_layout", Context.MODE_PRIVATE).getString("reading", null)))
    }

    @Test fun librarySplitsIntoVideoAndMusicTabs() {
        rule.setContent {
            MTPlayerTheme {
                LibraryScreen(
                    stats = StorageStats(), playlists = emptyList(), allTracks = emptyList(), recentlyPlayed = emptyList(), mostPlayed = emptyList(),
                    currentPlayingTrack = null, onCreatePlaylist = {}, onRenamePlaylist = { _, _ -> }, onDeletePlaylist = {}, onRemoveTrackFromPlaylist = { _, _ -> },
                    onReorderPlaylist = { _, _, _ -> }, onTrackClick = { _, _ -> }, onToggleFavorite = {}, onNavigateToMusic = {}, onNavigateToSettings = {},
                    onTrackOptionsClick = {},
                )
            }
        }
        rule.waitForIdle()
        assertTrue("Video / Music tabs", has("library_tab_video") && has("library_tab_music"))
        // r37 item 5: manga / novels stay on Reading; the Video tab shows the saved titles under category tabs.
        assertFalse("Video tab: no Reading shelf", has("lib_shelf_reading") || has("lib_shelf_book"))
        assertFalse("music is not on the Video tab", has("lib_fav_card"))
        assertTrue("layout sheet on the Video tab", has("shelf_layout_open"))
        assertTrue("category tabs", has("lib_cat_video"))
        assertFalse("vertical grid by default: no shelf plank", has("lib_shelf_cat_plank"))
        assertTrue(has("lib_shelf_title"))
        click("shelf_layout_open"); click("shelf_scroll_horizontal")
        assertTrue("horizontal shelves on request", has("lib_shelf_cat_plank"))
        click("library_tab_music")
        assertTrue("Music tab: liked songs", has("lib_fav_card"))
        assertFalse(has("lib_shelf_cat"))
        assertEquals("Reading keeps its own pick", ShelfLayout.Scroll.VERTICAL, ShelfLayout.state(ShelfLayout.Page.READING).value.scroll)
    }
}
