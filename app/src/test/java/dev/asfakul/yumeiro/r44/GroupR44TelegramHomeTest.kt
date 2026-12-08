/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.online.telegram.td.TgChat
import dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r44 N10 (owner): the Telegram home's banner, chat cards and rows come only from starred chats. */
class GroupR44TelegramHomeTest {
    private fun v(chat: Long, msg: Long, name: String) =
        TgVideo(chat, msg, msg.toInt(), "$name.mkv", "video/x-matroska", 200L * 1024 * 1024, 1400, 1280, 720, 1_000 + msg, "", 7)
    private val chats = listOf(TgChat(1, "Starred A", TgChat.Kind.CHANNEL, 0), TgChat(2, "Other", TgChat.Kind.CHANNEL, 0), TgChat(3, "Starred B", TgChat.Kind.GROUP, 0))
    private val all = listOf(v(1, 10, "Show One"), v(2, 99, "Other Show"), v(3, 20, "Film Two"), v(2, 98, "Other Film"))

    @Test fun onlyStarredChatsReachTheHome() {
        val starred = listOf(3L, 1L)
        val mine = TgHomeFeed.fromStarred(all, starred)
        assertTrue(mine.none { it.chatId == 2L })
        val cards = TgHomeFeed.chatCards(mine, chats, starred)
        assertEquals(setOf(1L, 3L), cards.map { it.chatId }.toSet())
        val spot = TgHomeFeed.spotlight(mine, cards.map { it.chatId })
        assertTrue(spot.isNotEmpty() && spot.none { it.chatId == 2L })
        assertEquals(listOf(3L, 1L), TgHomeFeed.chatRows(starred, mine.groupBy { it.chatId }).map { it.chatId })
    }

    @Test fun nothingStarredNothingShown() {
        assertTrue(TgHomeFeed.fromStarred(all, emptyList()).isEmpty())
    }
}
