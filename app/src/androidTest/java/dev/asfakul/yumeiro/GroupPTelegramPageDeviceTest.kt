/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.telegram.td.TgChat
import dev.asfakul.yumeiro.online.telegram.td.TgCounts
import dev.asfakul.yumeiro.ui.screens.sites.TelegramChatsList
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B8 (beta chapter), rebuilt in r31 §11, log tag YuGroupP: the signed-in chats list, driven with plain data (signing
 * in to a real Telegram account is MANUAL, P-B8-REAL). Kind chips scroll with the list; each chat has a star and
 * shows how many videos it holds; the Starred chip shows only starred chats; search matches word by word.
 */
@RunWith(AndroidJUnit4::class)
class GroupPTelegramPageDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuGroupP", s)
    private fun n(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun tap(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performClick(); rule.waitForIdle() }
    private fun texts(): List<String> = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true)
        .fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
    private fun state(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.StateDescription)

    @Test fun b8_chipsStarsCountsAndSearch() {
        val chats = (1..40).map { i ->
            TgChat(i.toLong(), when (i % 3) { 0 -> "Anime channel $i"; 1 -> "Movie group $i"; else -> "Friend $i" },
                when (i % 3) { 0 -> TgChat.Kind.CHANNEL; 1 -> TgChat.Kind.GROUP; else -> TgChat.Kind.PRIVATE }, 0)
        }
        var query by mutableStateOf("")
        val starred = mutableStateListOf<Long>()
        var opened = 0L
        rule.setContent {
            MTPlayerTheme {
                TelegramChatsList(
                    chats = chats, starred = starred.toList(), loading = false, error = null, query = query,
                    photo = { null }, counts = { id -> TgCounts(id.toInt() * 2, 0, 0) },
                    onOpen = { opened = it.id }, onStar = { c -> if (c.id in starred) starred.remove(c.id) else starred.add(c.id) }, onRetry = {},
                )
            }
        }
        rule.waitForIdle()
        assertTrue("B8: kind chips in the list", n("tg_kinds") == 1 && n("tg_kind_channels") == 1)
        assertEquals("r31: no Starred chip before anything is starred", 0, n("tg_kind_starred"))
        rule.waitUntil(5_000) { texts().any { "2 videos" in it } }
        assertTrue("r31: each row says how many videos the chat holds", texts().any { it.contains("Group · 2 videos") })

        // Star two chats: their stars read Starred, and the Starred chip filters to them.
        tap("tg_star_3"); tap("tg_star_6")
        assertEquals("r31: star toggles", "Starred", state("tg_star_3"))
        assertEquals("r31: Starred chip appears", 1, n("tg_kind_starred"))
        tap("tg_kind_starred")
        val shown = (1..40).filter { n("tg_chat_$it") > 0 }
        log("GROUPP_R31 starred shown=$shown")
        assertEquals("r31: Starred shows only starred chats", listOf(3, 6), shown)
        tap("tg_star_6")
        assertTrue("r31: unstarring removes it from Starred", n("tg_chat_6") == 0 && n("tg_chat_3") == 1)
        tap("tg_kind_starred")

        // Search, word by word in any order.
        query = "channel anime"
        rule.waitForIdle()
        val found = (1..40).filter { n("tg_chat_$it") > 0 }
        log("GROUPP_R31 search shown=$found")
        assertTrue("B8: search narrows to matching chats (any word order)", found.isNotEmpty() && found.all { it % 3 == 0 })
        query = "zzz-none"
        rule.waitForIdle()
        assertTrue("B8: no-match line with a hint", n("tg_chats_empty") == 1 && texts().any { "Try part of the name" in it })
        query = ""
        rule.waitForIdle()

        // Kind chip.
        tap("tg_kind_groups")
        val groups = (1..12).filter { n("tg_chat_$it") > 0 }
        assertTrue("B8: Groups chip shows groups only", groups.isNotEmpty() && groups.all { it % 3 == 1 })
        tap("tg_kind_all")
        tap("tg_chat_1")
        assertEquals("a row opens its chat", 1L, opened)
        log("GROUPP_B8_RESULT PASS")
    }
}
