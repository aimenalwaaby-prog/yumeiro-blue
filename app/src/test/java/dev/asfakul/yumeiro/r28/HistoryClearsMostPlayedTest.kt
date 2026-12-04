/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.PlayCounts
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R28 item 40: every way of clearing the watch history also clears Home › Most played (PlayCounts). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HistoryClearsMostPlayedTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() {
        Privacy.setIncognito(ctx, false)
        OnlineHistory.clear(ctx); YtHistory.clear(ctx)
        PlayCounts.resetForTests(); ctx.getSharedPreferences("play_counts", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun tidy() { OnlineHistory.clear(ctx); YtHistory.clear(ctx); PlayCounts.resetForTests() }

    private fun detail(name: String, api: String = "Demo") = OnlineDetail(
        api, "https://x/$name", name, OnlineKind.MOVIE, "Movie", null, null, emptyMap(), null, 2020,
        emptyList(), null, null, null, "https://x/$name", emptyMap(), emptyMap(), emptyList(),
    )
    private fun watch(d: OnlineDetail, adult: Boolean = false) {
        OnlineHistory.record(ctx, d, "", null, 300_000, 1_200_000)
        PlayCounts.record(ctx, PlayCounts.Kind.ONLINE, PlayCounts.onlineId(d.api, d.url), d.name, d.api, null, api = d.api, url = d.url, adult = adult)
    }
    private fun ids(kind: PlayCounts.Kind) = PlayCounts.entries.value.filter { it.kind == kind }.map { it.id }.toSet()
    private fun reloadIds(): Set<String> { PlayCounts.resetForTests(); PlayCounts.ensureLoaded(ctx); return PlayCounts.entries.value.map { it.key }.toSet() }

    @Test fun clearingYumixHistoryClearsItsPlaysOnly() {
        watch(detail("A")); watch(detail("B"))
        PlayCounts.record(ctx, PlayCounts.Kind.YOUTUBE, "yt1", "y", "ch", null)
        PlayCounts.record(ctx, PlayCounts.Kind.DEVICE, "42", "clip", "", null)
        OnlineHistory.clear(ctx)
        assertTrue(ids(PlayCounts.Kind.ONLINE).isEmpty())
        // The other kinds go with their own histories, not this one.
        assertEquals(setOf("YOUTUBE:yt1", "DEVICE:42"), reloadIds())
    }

    @Test fun youTubeHistoryClearClearsYouTubePlays() {
        val yt = YtItem("yt1", "https://www.youtube.com/watch?v=yt1", "y", "ch")
        YtHistory.record(ctx, yt)
        PlayCounts.record(ctx, PlayCounts.Kind.YOUTUBE, "yt1", "y", "ch", null)
        watch(detail("A"))
        YtHistory.clear(ctx)
        assertEquals(setOf("ONLINE:Demo|https://x/A"), reloadIds())
    }

    @Test fun removingOneTitleRemovesItsPlays_UndoBringsThemBack() {
        watch(detail("A")); watch(detail("A")); watch(detail("B"))
        val key = OnlineHistory.entries.value.first { it.name == "A" }.key
        val removed = OnlineHistory.removeWhere(ctx) { it.key == key }
        assertEquals(setOf("Demo|https://x/B"), ids(PlayCounts.Kind.ONLINE))
        assertEquals(1, removed.plays.size)
        OnlineHistory.restore(ctx, removed)
        val back = PlayCounts.entries.value.first { it.id == "Demo|https://x/A" }
        assertEquals(2, back.count)
        OnlineHistory.remove(ctx, "Demo", "https://x/B")
        assertTrue("Demo|https://x/B" !in ids(PlayCounts.Kind.ONLINE))
    }

    @Test fun clearing18PlusHistoryClearsAdultPlaysEvenWithoutAHistoryEntry() {
        watch(detail("Safe"))
        watch(detail("Hot"), adult = true)
        // An 18+ play whose history entry is already gone (counted, then removed elsewhere).
        PlayCounts.record(ctx, PlayCounts.Kind.ONLINE, "Other|u9", "n", "Other", null, api = "Other", url = "u9", adult = true)
        OnlineHistory.clearAdult(ctx)
        assertEquals(setOf("Demo|https://x/Safe"), ids(PlayCounts.Kind.ONLINE))
    }

    @Test fun forgetAndRestoreKeepANewerCount() {
        PlayCounts.record(ctx, PlayCounts.Kind.DEVICE, "1", "a", "", null)
        val gone = PlayCounts.forget(ctx) { it.id == "1" }
        assertTrue(PlayCounts.entries.value.isEmpty())
        PlayCounts.record(ctx, PlayCounts.Kind.DEVICE, "1", "a", "", null)
        PlayCounts.record(ctx, PlayCounts.Kind.DEVICE, "1", "a", "", null)
        PlayCounts.restore(ctx, gone)
        assertEquals(2, PlayCounts.entries.value.single().count)
        assertEquals(setOf("DEVICE:1"), reloadIds())
    }
}
