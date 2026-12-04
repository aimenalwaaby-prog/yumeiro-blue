/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33 item 28 "Tab redesign + swipe left / right to switch tabs".
 *  a the real Reading page: swipe left on the shelf goes to Novels, swipe right comes back to Manga; the tabs are the
 *    sliding-pill style (one track, the picked tab marked selected);
 *  b a pill tab row with content: swipe left / right moves one tab; scrolling the list up / down and dragging a row
 *    that scrolls sideways never switch the tab; the last tab does not wrap.
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class GroupR33TabsDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun selected(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrElse(SemanticsProperties.Selected) { false } == true
    private fun result(id: String, ok: Boolean, note: String) = Log.i("YuR33Tabs", "R33TABS_RESULT_$id ${if (ok) "PASS" else "FAIL"} $note")

    @Test fun a_readingPageSwipesBetweenMangaAndNovels() {
        rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        rule.waitForIdle()
        assertTrue("opens on Manga", selected("reading_tab_manga") && has("reading_tabs"))
        rule.onNodeWithTag("tab_swipe", true).performTouchInput { swipeLeft(startX = right * 0.85f, endX = right * 0.15f, durationMillis = 250) }
        rule.waitForIdle()
        val toNovels = selected("reading_tab_novels") && has("reading_novels")
        rule.onNodeWithTag("tab_swipe", true).performTouchInput { swipeRight(startX = right * 0.15f, endX = right * 0.85f, durationMillis = 250) }
        rule.waitForIdle()
        val back = selected("reading_tab_manga") && has("reading_library")
        result("A", toNovels && back, "toNovels=$toNovels back=$back")
        assertTrue("swipe left opens Novels", toNovels)
        assertTrue("swipe right returns to Manga", back)
    }

    @Test fun b_pillRowSwipesButListsAndRowsKeepTheirGestures() {
        var tab by mutableIntStateOf(0)
        rule.setContent {
            MTPlayerTheme {
                val labels = remember { listOf("One", "Two", "Three") }
                Column(Modifier.fillMaxSize()) {
                    PillTabRow(labels, tab, { tab = it }, "t_tab")
                    LazyColumn(Modifier.fillMaxSize().testTag("t_list").tabSwipe(tab, labels.size, { tab = it })) {
                        item { LazyRow(Modifier.fillMaxWidth().height(120.dp).testTag("t_row")) { items(30) { Box(Modifier.size(100.dp)) { Text("c$it") } } } }
                        items(60) { Text("row $it", Modifier.fillMaxWidth().height(56.dp)) }
                    }
                }
            }
        }
        rule.waitForIdle()
        val list = rule.onNodeWithTag("t_list", true)
        list.performTouchInput { swipeLeft(startX = right * 0.85f, endX = right * 0.15f, durationMillis = 250) }; rule.waitForIdle()
        val next = tab == 1 && selected("t_tab_1")
        list.performTouchInput { swipeUp() }; rule.waitForIdle()
        list.performTouchInput { swipeDown() }; rule.waitForIdle()
        val verticalKept = tab == 1
        rule.onNodeWithTag("t_row", true).performTouchInput { swipeLeft(startX = right * 0.9f, endX = right * 0.1f, durationMillis = 250) }; rule.waitForIdle()
        val rowKept = tab == 1
        list.performTouchInput { swipeLeft(startX = right * 0.85f, endX = right * 0.15f, durationMillis = 250) }; rule.waitForIdle()
        list.performTouchInput { swipeLeft(startX = right * 0.85f, endX = right * 0.15f, durationMillis = 250) }; rule.waitForIdle()
        val clamped = tab == 2
        list.performTouchInput { swipeRight(startX = right * 0.15f, endX = right * 0.85f, durationMillis = 250) }; rule.waitForIdle()
        val prev = tab == 1 && selected("t_tab_1")
        result("B", next && verticalKept && rowKept && clamped && prev, "next=$next vertical=$verticalKept row=$rowKept clamp=$clamped prev=$prev")
        assertTrue("swipe left = next tab", next)
        assertTrue("vertical scroll keeps the tab", verticalKept)
        assertTrue("a sideways row keeps its drag", rowKept)
        assertEquals("last tab does not wrap", 2, if (clamped) 2 else tab)
        assertTrue("swipe right = previous tab", prev)
    }
}
