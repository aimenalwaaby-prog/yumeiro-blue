package dev.asfakul.yumeiro.r36

import dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r36 N4 (owner: Telegram home like TMPlayer's, in our home's look, banner = Yumix playing cards). */
class TelegramHomeFeedTest {
    private val big = 700L * 1024 * 1024
    private fun v(chat: Long, msg: Long, name: String, date: Long, size: Long = big, thumb: Int = 5, audio: Boolean = false) =
        TgVideo(chat, msg, 1, name, "video/mp4", size, 1200, 1920, 1080, date, "", thumb, audio)

    @Test fun bannerIsNewestDifferentTitlesWithPictures() {
        val pages = listOf(
            listOf(
                v(1, 1, "Dune.Part.Two.2024.1080p.WEB-DL.mkv", 50),
                v(1, 2, "Dune Part Two 2024 720p.mp4", 60),
                v(1, 3, "Show.S01E01.1080p.mkv", 40),
                v(1, 4, "Show.S01E02.1080p.mkv", 45),
            ),
            listOf(
                v(2, 7, "clip.mp4", 99, size = 3L * 1024 * 1024),
                v(2, 8, "song.mp3", 98, audio = true),
                v(2, 9, "No Picture.mkv", 97, thumb = 0),
                v(2, 10, "Interstellar (2014) [4K].mkv", 30),
            ),
        )
        val f = TgHomeFeed.featured(pages)
        assertEquals(listOf(2L, 4L, 10L), f.map { it.messageId })
        assertTrue(TgHomeFeed.featured(emptyList()).isEmpty())
        assertEquals(1, TgHomeFeed.featured(pages, max = 1).size)
    }

    @Test fun copiesAndEpisodesShareATitle() {
        assertEquals(TgHomeFeed.titleKey(v(1, 1, "Dune.Part.Two.2024.1080p.WEB-DL.mkv", 0)), TgHomeFeed.titleKey(v(1, 2, "Dune Part Two 2024 720p.mp4", 0)))
        assertEquals(TgHomeFeed.titleKey(v(1, 1, "Show.S01E01.mkv", 0)), TgHomeFeed.titleKey(v(1, 2, "Show S01E09 1080p.mkv", 0)))
        assertFalse(TgHomeFeed.titleKey(v(1, 1, "Dune.mkv", 0)) == TgHomeFeed.titleKey(v(1, 2, "Arrival.mkv", 0)))
    }

    @Test fun oneRowPerStarredChatWithSeeAllOnlyWhenMore() {
        val many = (1L..13L).map { v(3, it, "Clip $it.mp4", it) }
        val rows = TgHomeFeed.chatRows(listOf(3, 4, 5, 3), mapOf(3L to many, 4L to listOf(v(4, 1, "A.mkv", 1)), 5L to emptyList()))
        assertEquals(listOf(3L, 4L), rows.map { it.chatId })
        assertEquals(12, rows[0].videos.size)
        assertEquals(13L, rows[0].videos.first().messageId)
        assertTrue(rows[0].more)
        assertFalse(rows[1].more)
    }
}
