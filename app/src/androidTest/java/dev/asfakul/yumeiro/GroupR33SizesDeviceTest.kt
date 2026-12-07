/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.components.SegmentedTabs
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33 item 25 "Size audit vs AnymeX / Zangetsu: fonts, tabs, buttons, icons slightly smaller and consistent app-wide",
 * measured as drawn on the device: tab pills 40 dp, segmented tabs 44 dp, filter pills 34 dp, titleLarge 17 sp.
 * r41 item 53 (one more step for Pixel 6a): tab pills 36 dp, segmented tabs 40 dp, filter pills 32 dp.
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class GroupR33SizesDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun h(tag: String): Dp = rule.onNodeWithTag(tag, true).getBoundsInRoot().let { it.bottom - it.top }

    @Test fun a_tabsButtonsAndTitleAsDrawn() {
        var title = 0f
        rule.setContent {
            MTPlayerTheme {
                title = MaterialTheme.typography.titleLarge.fontSize.value
                Column {
                    PillTabRow(listOf("One", "Two"), 0, {}, "sz_tab")
                    SegmentedTabs(listOf("A", "B"), 0, {}, { "sz_seg_$it" }, containerTag = "sz_seg")
                    FilterPill("Filter", false, {}, testTag = "sz_pill")
                    Text("Title", style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("sz_title"))
                }
            }
        }
        rule.waitForIdle()
        val tab = h("sz_tab_0"); val seg = h("sz_seg"); val pill = h("sz_pill")
        Log.i("YuR33Size", "R33SIZE_RESULT_A ${if (tab == 36.dp && seg == 40.dp && pill == 32.dp && title == 17f) "PASS" else "FAIL"} tab=$tab seg=$seg pill=$pill title=$title")
        assertEquals("tab pill", 36f, tab.value, 0.6f)
        assertEquals("segmented tabs", 40f, seg.value, 0.6f)
        assertEquals("filter pill", 32f, pill.value, 0.6f)
        assertTrue("titleLarge one step under 18 sp: $title", title == 17f)
    }
}
