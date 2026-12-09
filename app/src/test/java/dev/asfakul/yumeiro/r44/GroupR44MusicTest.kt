/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.music.SongEdits
import dev.asfakul.yumeiro.service.PlaybackService
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.music.SpeedDial
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** r44 Group C (music): speed dial tiles, song edits, one stream lookup per song, a quicker start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class GroupR44MusicTest {
    private val realFetch = YouTube.fetchInfo

    @After fun restore() { YouTube.fetchInfo = realFetch; SongEdits.resetForTests() }

    private fun yt(id: String) = YtItem(id = id, url = YouTube.watchUrl(id), title = "T $id", channel = "C")

    @Test fun speedDialPinsFirstEachSongOnceAtMostNine() {
        val pinned = listOf(yt("p1"), yt("h1"))
        val history = (1..5).map { yt("h$it") }
        val picks = (1..8).map { yt("q$it") }
        val tiles = SpeedDial.tiles(pinned, history, picks)
        assertEquals(SpeedDial.SIZE, tiles.size)
        assertEquals(listOf("p1", "h1", "h2", "h3", "h4", "h5", "q1", "q2", "q3"), tiles.map { it.id })
        assertEquals(listOf("q1"), SpeedDial.tiles(emptyList(), emptyList(), listOf(yt("q1"), yt("q1"))).map { it.id })
    }

    @Test fun songEditsRoundTripAndBlankKeepsOriginal() {
        val edits = mapOf(
            "yt:abc" to SongEdits.Edit(title = "New \"title\"", artist = "", album = "Album é"),
            "content://media/1" to SongEdits.Edit(artist = "Someone"),
        )
        assertEquals(edits, SongEdits.decode(SongEdits.encode(edits)))
        assertEquals(emptyMap<String, SongEdits.Edit>(), SongEdits.decode(null))
        assertEquals(emptyMap<String, SongEdits.Edit>(), SongEdits.decode("not json"))
        val track = AudioTrack(id = "yt:abc", title = "Old", artist = "Artist", album = "Al", durationMs = 1L, uri = "mtyt://abc")
        val shown = SongEdits.apply(track, edits)
        assertEquals("New \"title\"", shown.title)
        assertEquals("Artist", shown.artist)
        assertEquals("Album é", shown.album)
        assertEquals("a song without edits is unchanged", "Old", SongEdits.apply(track.copy(id = "yt:other"), edits).title)
    }

    /** A warm-up and the player asking at once share one request; a forced refresh still asks again. */
    @Test fun oneLookupPerSongAtATime() {
        val calls = AtomicInteger()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val id = "r44mSingle1"
        YouTube.invalidate(id)
        YouTube.fetchInfo = { asked ->
            calls.incrementAndGet()
            inside.countDown()
            release.await(5, TimeUnit.SECONDS)
            StreamInfo(0, YouTube.watchUrl(asked), YouTube.watchUrl(asked), StreamType.AUDIO_STREAM, asked, "Song $asked", 0)
        }
        var first: StreamInfo? = null
        var second: StreamInfo? = null
        val a = Thread { first = YouTube.infoBlocking(id, false) }.apply { start() }
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        val b = Thread { second = YouTube.infoBlocking(id, false) }.apply { start() }
        Thread.sleep(300)
        release.countDown()
        a.join(5_000); b.join(5_000)
        assertEquals("the second ask joined the first", 1, calls.get())
        assertSame(first, second)
        assertTrue(YouTube.isWarm(id))
        YouTube.infoBlocking(id, false)
        assertEquals("a known song needs no lookup", 1, calls.get())
        YouTube.infoBlocking(id, true)
        assertEquals("a forced refresh asks again", 2, calls.get())
    }

    @Test fun musicStartsAfterAShortBuffer() {
        assertTrue(PlaybackService.MUSIC_START_BUFFER_MS in 500..1_000)
        assertTrue(PlaybackService.MUSIC_REBUFFER_MS >= PlaybackService.MUSIC_START_BUFFER_MS)
    }
}
