/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r35

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.music.FavoriteLook
import dev.asfakul.yumeiro.data.repository.OfflineMediaRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R35 item 1: the heart works for songs outside the phone's library (YouTube Music and others). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicFavoriteTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val yt = AudioTrack(id = "yt:abc123", title = "Song", artist = "Artist", album = "YouTube Music",
        durationMs = 180_000, uri = "ytaudio://abc123", albumArtUri = "https://lh3.googleusercontent.com/x")

    @Before fun clean() { ctx.getSharedPreferences("mt_player_music_prefs", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun playerHeartFillsForASongOutsideTheLibrary() {
        assertTrue("liked YouTube song shows a full heart", FavoriteLook.mark(yt, emptyMap(), setOf(yt.id)).isFavorite)
        assertFalse(FavoriteLook.mark(yt.copy(isFavorite = true), emptyMap(), emptySet()).isFavorite)
        val lib = yt.copy(id = "42", title = "Fresh title")
        assertEquals("library copy still wins", "Fresh title", FavoriteLook.mark(lib.copy(title = "Old"), mapOf("42" to lib), setOf("42")).title)
    }

    @Test fun likedOutsideSongIsListedAndSurvivesRestart() = runBlocking {
        val r = OfflineMediaRepository(ctx)
        r.toggleFavorite(yt)
        assertTrue(yt.id in r.favoriteTrackIds.first())
        assertEquals(listOf(yt.id), r.favoriteOutsideTracks.first().map { it.id })
        val again = OfflineMediaRepository(ctx).favoriteOutsideTracks.first().single()
        assertEquals("details kept for playing later", "ytaudio://abc123", again.uri)
        assertTrue(again.isFavorite)
        OfflineMediaRepository(ctx).toggleFavorite(yt)
        assertTrue("unlike removes it", OfflineMediaRepository(ctx).favoriteOutsideTracks.first().isEmpty())
    }
}
