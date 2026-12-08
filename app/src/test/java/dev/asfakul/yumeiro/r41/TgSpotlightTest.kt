/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.assertTextContains
import dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.screens.sites.TgSpotlight
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r41 item 52: Telegram Home spotlight. Videos from every channel and group, in turns, one per title; a 3D fan
 * cover-flow with the chat, the title and Watch now (which plays the middle card); a swipe moves it on.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class TgSpotlightTest {
    @get:Rule val rule = createComposeRule()
    private val big = 700L * 1024 * 1024
    private fun v(chat: Long, msg: Long, name: String, date: Long, size: Long = big, thumb: Int = 5, audio: Boolean = false) =
        TgVideo(chat, msg, 1, name, "video/mp4", size, 1440, 1920, 1080, date, "", thumb, audio)

    private val pool = listOf(
        // Chat 1 posts a lot; chats 2 and 3 a little. Every chat must still get a card.
        v(1, 1, "Solo.Leveling.S01E01.1080p.mkv", 100), v(1, 2, "Solo.Leveling.S01E01.720p.mkv", 99), v(1, 3, "Solo.Leveling.S01E02.mkv", 98),
        v(1, 4, "Frieren.S01E01.mkv", 97), v(1, 5, "Dandadan.S01E01.mkv", 96),
        v(2, 6, "Demon.Slayer.Hashira.Training.E01.mkv", 60), v(2, 7, "clip.mp4", 95, size = 3L * 1024 * 1024),
        v(3, 8, "Kaiju.No.8.E01.mkv", 30),
        v(4, 9, "not-shown.mkv", 200), // a chat that is not a channel / group with videos
        v(2, 10, "song.mp3", 120, audio = true), v(3, 11, "nothumb.mkv", 130, thumb = 0),
    )

    @Test fun takesEveryChatInTurnsOnePerTitle() {
        val s = TgHomeFeed.spotlight(pool, listOf(1L, 2L, 3L))
        assertEquals("first round: one per chat, chats by their newest video", listOf(1L, 2L, 3L), s.take(3).map { it.chatId })
        assertEquals("a chat's full-size file before a newer clip", 6L, s[1].messageId)
        assertTrue("no audio, no picture-less video, no other chat", s.none { it.audio || it.thumbFileId == 0 || it.chatId == 4L })
        assertEquals("one card per title (720p copy folded)", s.size, s.map { TgHomeFeed.titleKey(it) }.distinct().size)
        assertTrue(s.size <= TgHomeFeed.SPOTLIGHT_MAX)
        assertEquals(TgHomeFeed.SPOTLIGHT_MAX.coerceAtMost(7), TgHomeFeed.spotlight(pool + (20L..40L).map { v(5, it, "Title $it", it) }, listOf(1L, 2L, 3L, 5L)).size)
    }

    @Test fun coverFlowWithWatchNow() {
        val shown = TgHomeFeed.spotlight(pool, listOf(1L, 2L, 3L))
        val played = mutableListOf<Long>()
        val names = mapOf(1L to "Anime HD", 2L to "Demon Slayer Group", 3L to "Kaiju Channel")
        rule.setContent { MTPlayerTheme { TgSpotlight(shown, { null }, { names[it].orEmpty() }, onPlay = { played += it.messageId }) } }
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithTag("tg_spotlight_card", true).fetchSemanticsNodes().size)
        assertEquals(shown.size - 1, rule.onAllNodesWithTag("tg_spotlight_side", true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("tg_spotlight_chat", true).assertTextContains("ANIME HD", substring = true)
        rule.onNodeWithTag("tg_spotlight_watch", true).performClick()
        rule.waitForIdle()
        assertEquals(listOf(shown[0].messageId), played)
        rule.onNodeWithTag("tg_spotlight_strip", true).performTouchInput { swipeLeft(startX = centerX + 150f, endX = centerX - 150f) }
        rule.mainClock.advanceTimeBy(2_000); rule.waitForIdle()
        rule.onNodeWithTag("tg_spotlight_chat", true).assertTextContains("DEMON SLAYER GROUP", substring = true)
        rule.onNodeWithTag("tg_spotlight_watch", true).performClick()
        rule.waitForIdle()
        assertEquals(shown[1].messageId, played.last())
    }
}
