package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.online.telegram.td.TgChat
import dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r37 item 19 (owner): Telegram home = 3 playing cards from all chats, chat cards, Continue, then one row per chat. */
class TelegramHomeR37Test {
    private val big = 700L * 1024 * 1024
    private fun v(chat: Long, msg: Long, name: String, date: Long, size: Long = big, thumb: Int = 5) =
        TgVideo(chat, msg, 1, name, "video/mp4", size, 1200, 1920, 1080, date, "", thumb, false)

    private val chats = listOf(
        TgChat(1, "Movies HD", TgChat.Kind.CHANNEL, 11),
        TgChat(2, "Anime Group", TgChat.Kind.GROUP, 0),
        TgChat(3, "Friend", TgChat.Kind.PRIVATE, 0),
        TgChat(4, "Quiet channel", TgChat.Kind.CHANNEL, 0),
    )
    private val all = listOf(
        v(1, 1, "Dune.2024.mkv", 50), v(1, 2, "Arrival.mkv", 40),
        v(2, 3, "Show.S01E01.mkv", 90, size = 2L * 1024 * 1024),
        v(3, 4, "private.mp4", 99),
    )

    @Test fun topCardsAreThreeFromEveryChatEvenWhenFewAreBig() {
        val top = TgHomeFeed.topCards(all.filter { it.chatId != 3L })
        assertEquals(3, top.size)
        assertTrue(top.map { it.chatId }.toSet().containsAll(setOf(1L, 2L)))
    }

    @Test fun chatCardsAreEveryChannelAndGroupWithVideosOnly() {
        val cards = TgHomeFeed.chatCards(all, chats)
        assertEquals(listOf(2L, 1L), cards.map { it.chatId }) // newest first, no private chat, no empty channel
        assertEquals(11, cards.first { it.chatId == 1L }.photoFileId)
        assertEquals("Movies HD", cards.first { it.chatId == 1L }.title)
    }

    @Test fun starredChatsComeFirst() {
        assertEquals(1L, TgHomeFeed.chatCards(all, chats, starred = listOf(1L)).first().chatId)
    }

    @Test fun oneRowPerChatNewestFirst() {
        val rows = TgHomeFeed.chatRows(listOf(2L, 1L), all.groupBy { it.chatId })
        assertEquals(listOf(2L, 1L), rows.map { it.chatId })
        assertEquals(listOf(1L, 2L), rows[1].videos.map { it.messageId })
    }
}
