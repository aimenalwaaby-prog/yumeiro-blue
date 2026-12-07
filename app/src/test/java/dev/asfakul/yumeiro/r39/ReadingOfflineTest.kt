/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r39

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import dev.asfakul.yumeiro.sources.reading.ReadingDownloads
import dev.asfakul.yumeiro.sources.reading.ReadingDownloads.Choice
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** r39 item 31: manga and novel chapters downloaded for offline reading. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingOfflineTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val order = (1..10).map { "c$it" }

    @Before fun setUp() { File(ctx.filesDir, "novel_offline").deleteRecursively(); NovelOffline.rateLimitWaitMs = 0L; NovelOffline.pauseMs = 0L }
    @After fun tearDown() { File(ctx.filesDir, "novel_offline").deleteRecursively() }

    // ---- which chapters a choice means ----

    @Test fun nextStartsAfterTheFurthestReadChapter() {
        val read = setOf("c1", "c2", "c3")
        assertEquals(listOf("c4"), ReadingDownloads.pick(order, read, emptySet(), "c3", Choice.NEXT_1))
        assertEquals(listOf("c4", "c5", "c6", "c7", "c8"), ReadingDownloads.pick(order, read, emptySet(), "c3", Choice.NEXT_5))
    }

    @Test fun chapterBeingReadIsNextWhenNotFinished() {
        assertEquals(listOf("c4", "c5"), ReadingDownloads.pick(order, setOf("c1", "c2", "c3"), emptySet(), "c4", Choice.NEXT_5).take(2))
        assertEquals("c4", ReadingDownloads.pick(order, setOf("c1", "c2", "c3"), emptySet(), "c4", Choice.NEXT_1).single())
    }

    @Test fun nothingReadStartsAtTheFirstChapter() {
        assertEquals(listOf("c1"), ReadingDownloads.pick(order, emptySet(), emptySet(), null, Choice.NEXT_1))
    }

    @Test fun savedAndReadChaptersAreSkipped() {
        // Next goes on after the furthest read chapter (c6), like Mihon; skipped earlier chapters are for Unread.
        val r = ReadingDownloads.pick(order, setOf("c1", "c6"), setOf("c2", "c3"), null, Choice.NEXT_5)
        assertEquals(listOf("c7", "c8", "c9", "c10"), r)
        assertFalse("c6" in r)
        assertEquals(listOf("c8", "c9"), ReadingDownloads.pick(order, setOf("c1", "c6"), setOf("c7"), null, Choice.NEXT_5).take(2))
        assertEquals(listOf("c4", "c5", "c7", "c8", "c9", "c10"), ReadingDownloads.pick(order, setOf("c1", "c6"), setOf("c2", "c3"), null, Choice.UNREAD))
        assertEquals(order - setOf("c2", "c3"), ReadingDownloads.pick(order, setOf("c1"), setOf("c2", "c3"), null, Choice.ALL))
    }

    @Test fun nextPastTheEndIsEmpty() {
        assertTrue(ReadingDownloads.pick(order, order.toSet(), emptySet(), "c10", Choice.NEXT_10).isEmpty())
        assertTrue(ReadingDownloads.pick(emptyList(), emptySet(), emptySet(), null, Choice.ALL).isEmpty())
    }

    @Test fun sizesReadLikeDownloads() {
        assertEquals("12.5 MB", ReadingDownloads.size(12_500_000))
        assertEquals("4 KB", ReadingDownloads.size(4_200))
    }

    // ---- novel chapters on disk ----

    private val chapters = listOf(NovelChapter("Chapter 1", "/n/1", 1.0, null), NovelChapter("Chapter 2", "/n/2", 2.0, "2026-01-02"))
    private val book = NovelDetails("plug", "/n", "Solo Novel", "https://img/c.jpg", "Author", null, null, emptyList(), chapters)

    @Test fun savedChapterReadsWithoutTheSource() = runBlocking {
        NovelOffline.save(ctx, book, chapters[0]) { "<p>Hello</p><p>World</p>" }
        assertEquals("<p>Hello</p><p>World</p>", NovelOffline.read(ctx, "plug", "/n", "/n/1"))
        assertNull(NovelOffline.read(ctx, "plug", "/n", "/n/2"))
        assertEquals(setOf("/n/1"), NovelOffline.savedPaths(ctx, "plug", "/n"))
        // The title page opens offline with the whole chapter list (Previous / Next work).
        val d = assertNotNullOf(NovelOffline.details(ctx, "plug", "/n"))
        assertEquals("Solo Novel", d.name)
        assertEquals(listOf("/n/1", "/n/2"), d.chapters.map { it.path })
        assertEquals("2026-01-02", d.chapters[1].released)
        val b = NovelOffline.books(ctx).single()
        assertEquals(1, b.saved.size); assertTrue(b.bytes > 0)
    }

    @Test fun plainTextBecomesParagraphs() = runBlocking {
        NovelOffline.save(ctx, book, chapters[1]) { "Line one\nLine two" }
        assertEquals("<p>Line one</p><p>Line two</p>", NovelOffline.read(ctx, "plug", "/n", "/n/2"))
    }

    @Test fun emptyChapterIsNotSaved() = runBlocking {
        val r = runCatching { NovelOffline.save(ctx, book, chapters[0]) { "   " } }
        assertTrue(r.isFailure)
        assertNull(NovelOffline.read(ctx, "plug", "/n", "/n/1"))
        // No half file is left behind.
        assertTrue(File(ctx.filesDir, "novel_offline").walk().none { it.name.endsWith(".html.part") })
    }

    @Test fun rateLimitIsRetriedOnce() = runBlocking {
        var calls = 0
        NovelOffline.save(ctx, book, chapters[0]) { calls++; if (calls == 1) error("HTTP 429 Too Many Requests") else "<p>ok</p>" }
        assertEquals(2, calls)
        assertEquals("<p>ok</p>", NovelOffline.read(ctx, "plug", "/n", "/n/1"))
        var other = 0
        assertTrue(runCatching { NovelOffline.save(ctx, book, chapters[1]) { other++; error("HTTP 500") } }.isFailure)
        assertEquals(1, other)
    }

    @Test fun deleteRemovesChapterAndBook() = runBlocking {
        NovelOffline.save(ctx, book, chapters[0]) { "<p>a</p>" }
        NovelOffline.save(ctx, book, chapters[1]) { "<p>b</p>" }
        assertTrue(NovelOffline.delete(ctx, "plug", "/n", "/n/1"))
        assertEquals(setOf("/n/2"), NovelOffline.savedPaths(ctx, "plug", "/n"))
        NovelOffline.deleteBook(ctx, "plug", "/n")
        assertTrue(NovelOffline.books(ctx).isEmpty())
        assertNull(NovelOffline.details(ctx, "plug", "/n"))
    }

    private fun <T> assertNotNullOf(v: T?): T { assertNotNull(v); return v!! }
}
