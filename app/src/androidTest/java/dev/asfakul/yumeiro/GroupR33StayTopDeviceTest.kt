/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.components.ScrollMemory
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33b (owner, 4 Dec): the app opened on Continue watching instead of the very top. Yumix draws Continue watching
 * (local data) before the hero and the card hand (network); a list that starts at the top must stay at the top
 * when those sections arrive above it (LazyColumn used to follow the first row's key down). Log tag YuR33Top.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33StayTopDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    @Test fun a_sectionsArrivingAboveDoNotPushTheTopAway() {
        var late by mutableStateOf(false)
        var state: LazyListState? = null
        val key = "r33_top_test_" + SystemClock.uptimeMillis()
        rule.setContent {
                MTPlayerTheme {
                    val s = ScrollMemory.list(key)
                    state = s
                    Column(Modifier.fillMaxSize()) {
                        LazyColumn(Modifier.fillMaxSize().testTag("r33_top_list"), state = s) {
                            if (late) {
                                item("hero") { Text("Hero", Modifier.fillMaxWidth().height(420.dp).testTag("r33_top_hero")) }
                                item("yumix_deck") { Text("Cards", Modifier.fillMaxWidth().height(220.dp)) }
                            }
                            item("continue") { Text("Continue watching", Modifier.fillMaxWidth().height(200.dp).testTag("r33_top_continue")) }
                            items(30, key = { "row_$it" }) { Text("row $it", Modifier.fillMaxWidth().height(160.dp)) }
                        }
                    }
                }
        }
        rule.waitForIdle()
        SystemClock.sleep(300)
        late = true
        rule.waitForIdle(); SystemClock.sleep(500); rule.waitForIdle()
        val first = state!!.firstVisibleItemIndex to state!!.firstVisibleItemScrollOffset
        val ok = first == (0 to 0) && has("r33_top_hero")
        Log.i("YuR33Top", "R33TOP_RESULT_A ${if (ok) "PASS" else "FAIL"} first=$first hero=${has("r33_top_hero")}")
        assertEquals("the list stays at the very top", 0 to 0, first)
        assertTrue("the hero that arrived above is on screen", has("r33_top_hero"))
    }

}
