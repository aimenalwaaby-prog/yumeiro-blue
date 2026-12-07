/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Kind
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.ui.screens.youtube.ymSavedSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r37 item 18: playlist songs go to the phone's Music and play offline from YouTube Music. */
@RunWith(RobolectricTestRunner::class)
class PlaylistToMusicTest {
    private fun song(id: String, yt: String, status: Status = Status.DONE, at: Long = 1, hidden: Boolean = false, kind: Kind = Kind.YT_AUDIO) =
        OnlineDownloads.Item(id, "Song $yt", "YouTube", "https://www.youtube.com/watch?v=$yt", "Artist", "https://i.ytimg.com/vi/$yt/hqdefault.jpg", emptyMap(), "", false, emptyMap(), "s-$id.m4a",
            status = status, kind = kind, ytId = yt, finishedAt = at, hidden = hidden, publicUri = "content://media/external/audio/media/$at")

    @Test fun toMusicIsSaved() {
        val i = song("a", "AAAAAAAAAAA").copy(toMusic = true)
        val back = OnlineDownloads.from(OnlineDownloads.json(i))!!
        assertTrue(back.toMusic)
        assertFalse(OnlineDownloads.from(OnlineDownloads.json(i.copy(toMusic = false)))!!.toMusic)
    }

    @Test fun savedSongIsTheNewestFinishedNonHiddenAudio() {
        val items = listOf(
            song("1", "X", at = 5), song("2", "X", at = 9), song("3", "X", at = 20, hidden = true),
            song("4", "X", status = Status.RUNNING, at = 30), song("5", "X", at = 40, kind = Kind.YT_VIDEO), song("6", "Y", at = 3),
        )
        assertEquals("2", OnlineDownloads.savedSongOf(items, "X")!!.id)
        assertNull(OnlineDownloads.savedSongOf(items, "Z"))
        assertEquals(listOf("2", "6"), OnlineDownloads.savedSongs(items).map { it.id })
    }

    @Test fun shelfItemsAreMusic() {
        val y = ymSavedSong(song("1", "AAAAAAAAAAA"))
        assertEquals("AAAAAAAAAAA", y.id); assertTrue(y.music); assertEquals("Artist", y.channel)
    }
}
