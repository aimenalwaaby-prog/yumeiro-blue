/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r36 B1 (#62-1): hold a manga or novel chapter to mark it read (or not read), also every chapter up to it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChapterMarkReadTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val manga = MangaItem("yu_m", "yum://t", "Manga", null)
    private val novel = NovelItem("yu_n", "Novel", "yun://t", null)

    @Before fun setUp() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        MangaLibrary.unloadForTests(); java.io.File(ctx.filesDir, "manga/library.json").delete()
        NovelLibrary.resetForTests(); java.io.File(ctx.filesDir, NovelLibrary.FILE).delete()
    }

    @Test fun mangaMarkReadAndUnreadSurvivesARestart() {
        MangaLibrary.markRead(ctx, manga, listOf("c1", "c2", "c3"), true)
        MangaLibrary.markRead(ctx, manga, listOf("c2"), false)
        MangaLibrary.flush(); MangaLibrary.unloadForTests(); MangaLibrary.load(ctx)
        assertEquals(listOf("c1", "c3"), MangaLibrary.get("yu_m", "yum://t")?.readChapters)
        // A mark alone doesn't put the title in Continue reading.
        assertTrue(MangaLibrary.history().none { it.url == "yum://t" })
    }

    @Test fun novelMarkReadAndUnreadSurvivesARestart() {
        NovelLibrary.markRead(ctx, novel, listOf("p1", "p2"), true)
        NovelLibrary.markRead(ctx, novel, listOf("p1"), false)
        NovelLibrary.resetForTests(); NovelLibrary.ensureLoaded(ctx)
        assertEquals(listOf("p2"), NovelLibrary.get("yu_n", "yun://t")?.readChapters)
        assertTrue(NovelLibrary.history().none { it.path == "yun://t" })
    }

    @Test fun novelChapterReadToTheEndCountsAsRead() {
        NovelLibrary.progress(ctx, novel, NovelChapter("One", "p1", 1.0, null), 0, 0.5f)
        assertFalse(NovelLibrary.get("yu_n", "yun://t")!!.readChapters.contains("p1"))
        NovelLibrary.progress(ctx, novel, NovelChapter("One", "p1", 1.0, null), 0, 1f)
        assertTrue(NovelLibrary.get("yu_n", "yun://t")!!.readChapters.contains("p1"))
    }

    @Test fun incognitoMarksNothing() {
        Privacy.setIncognito(ctx, true)
        MangaLibrary.markRead(ctx, manga, listOf("c9"), true)
        NovelLibrary.markRead(ctx, novel, listOf("p9"), true)
        Privacy.setIncognito(ctx, false)
        assertTrue(MangaLibrary.get("yu_m", "yum://t")?.readChapters.orEmpty().isEmpty())
        assertTrue(NovelLibrary.get("yu_n", "yun://t")?.readChapters.orEmpty().isEmpty())
    }
}
