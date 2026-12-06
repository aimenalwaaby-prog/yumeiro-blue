/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.screens.online.PlayingCard
import dev.asfakul.yumeiro.ui.screens.online.YumixDeck
import dev.asfakul.yumeiro.ui.screens.online.YumixDeckRow
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r36 R4 (#25 Firestick remote): the playing cards (the Yumix hand and, new in N4, the Telegram home banner) are
 * reached with the D-pad alone and OK opens the focused card. Real key events (`input keyevent`), LocalTvMode on.
 * Log tag YuR36TvFocus (R36_TV_FOCUS ...).
 */
@RunWith(AndroidJUnit4::class)
class GroupR36TvFocusDeviceTest {
    @get:Rule val compose = createComposeRule()

    private fun key(code: Int) { FirstRun.shell("input keyevent $code"); Thread.sleep(350); compose.waitForIdle() }
    private fun focusedTag(): String = compose.onAllNodes(isFocused(), true).fetchSemanticsNodes()
        .firstNotNullOfOrNull { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null } }.orEmpty()

    @Test fun dpadReachesEveryPlayingCardAndOkOpensIt() {
        val opened = mutableListOf<String>()
        val faces = listOf(YumixDeck.Card.GENRES, YumixDeck.Card.COMING_UP, YumixDeck.Card.DISCOVER).map { YumixDeck.Face(it, emptyList()) }
        compose.setContent {
            CompositionLocalProvider(LocalTvMode provides true) {
                MTPlayerTheme {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        YumixDeckRow(faces, onPick = { opened += "yumix_deck_${it.tag}" })
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            listOf(1L, 2L, 3L).forEachIndexed { i, id ->
                                PlayingCard("Title $id", "新", null, i, true, "tg_featured_$id") { opened += "tg_featured_$id" }
                            }
                        }
                    }
                }
            }
        }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("yumix_deck", true).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(1_200) // the hand is dealt in
        val want = faces.map { "yumix_deck_${it.card.tag}" } + listOf("tg_featured_1", "tg_featured_2", "tg_featured_3")
        val seen = LinkedHashSet<String>()
        key(20) // DPAD_DOWN: the first press puts focus in the page
        seen += focusedTag()
        repeat(3) { key(22); seen += focusedTag() } // DPAD_RIGHT along the Yumix hand
        key(20); seen += focusedTag() // DPAD_DOWN to the Telegram banner
        repeat(3) { key(21); seen += focusedTag() } // DPAD_LEFT back along it
        repeat(3) { key(22); seen += focusedTag() }
        seen.remove("")
        val missing = want.filter { it !in seen }
        Log.i("YuR36TvFocus", "R36_TV_FOCUS seen=$seen missing=$missing")
        FirstRun.shot("r36_tv_focus_cards")
        assertTrue("cards the remote never reached: $missing (seen $seen)", missing.isEmpty())
        val at = focusedTag()
        key(23) // DPAD_CENTER
        Log.i("YuR36TvFocus", "R36_TV_FOCUS ok on=$at opened=$opened")
        assertEquals("OK opens the focused card", listOf(at), opened)
    }
}
