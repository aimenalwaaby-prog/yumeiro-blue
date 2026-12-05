/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.repository.OfflineMediaRepository
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 B5 (#62-5): Music's history can be edited. One song leaves "Played recently" (device) or "Played online"
 * (YouTube Music), with Undo; Clear empties a shelf. Videos in the YouTube history and play counts stay.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MusicHistoryRemoveTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun song(id: String) = YtItem(id, "https://music.youtube.com/watch?v=$id", "Song $id", "Artist", music = true)
    private fun video(id: String) = YtItem(id, "https://youtube.com/watch?v=$id", "Video $id", "Channel")

    @Before fun clean() {
        ctx.getSharedPreferences("mt_player_music_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        YtHistory.clear(ctx)
    }

    @Test fun deviceSongLeavesPlayedRecentlyAndComesBack() = runBlocking {
        val r = OfflineMediaRepository(ctx)
        r.setRecentlyPlayedIds(listOf("a", "b", "c"))
        val before = r.recentlyPlayedIds()
        r.setRecentlyPlayedIds(before - "b")
        assertEquals(listOf("a", "c"), OfflineMediaRepository(ctx).recentlyPlayedIds())
        r.setRecentlyPlayedIds(before) // Undo
        assertEquals(listOf("a", "b", "c"), OfflineMediaRepository(ctx).recentlyPlayedIds())
    }

    @Test fun onlineSongLeavesHistoryVideosStay() {
        listOf(song("s1"), video("v1"), song("s2")).asReversed().forEach { YtHistory.add(ctx, it) }
        val before = YtHistory.removeWhere(ctx) { it.id == "s1" }
        assertEquals(listOf("v1", "s2"), YtHistory.items.value.map { it.id })
        YtHistory.restore(ctx, before)
        assertEquals(listOf("s1", "v1", "s2"), YtHistory.items.value.map { it.id })
        YtHistory.removeWhere(ctx) { it.music } // Clear "Played online"
        assertEquals(listOf("v1"), YtHistory.items.value.map { it.id })
        assertEquals(listOf("v1"), YtHistory.decode(ctx.getSharedPreferences("yt_history", Context.MODE_PRIVATE).getString("items", null)).map { it.id })
    }
}
