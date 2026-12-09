/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.ui.screens.watch.WatchActionBar
import dev.asfakul.yumeiro.ui.screens.watch.WatchBarSegment
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r44 N5 (owner): the player's Details / Subtitles / Download / Like / More bar works like the bottom navigation bar. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h900dp")
class GroupR44PlayerBarTest {
    @get:Rule val rule = createComposeRule()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun width(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot.width
    private fun desc(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }

    @Test fun openTabIsTheLabelledPillOthersAreIcons() {
        rule.mainClock.autoAdvance = true
        rule.setContent {
            MTPlayerTheme {
                var tab by remember { mutableStateOf(0) }
                WatchActionBar {
                    WatchBarSegment(Icons.Outlined.Info, "Details", "seg_details", selected = tab == 0, role = androidx.compose.ui.semantics.Role.Tab) { tab = 0 }
                    WatchBarSegment(Icons.Default.ClosedCaption, "Subtitles", "seg_subs", selected = tab == 1, role = androidx.compose.ui.semantics.Role.Tab) { tab = 1 }
                    WatchBarSegment(Icons.Default.Download, "Download", "seg_dl") {}
                }
            }
        }
        rule.waitForIdle()
        assertEquals("only the open tab shows its label", 1, count("seg_details_label"))
        assertEquals(0, count("seg_subs_label")); assertEquals(0, count("seg_dl_label"))
        assertTrue("open tab is wider", width("seg_details") > width("seg_subs") * 1.5f)
        assertEquals("icon-only segments keep their name for TalkBack", listOf("Download"), desc("seg_dl"))
        rule.onNodeWithTag("seg_subs", true).performClick(); rule.waitForIdle()
        assertEquals(1, count("seg_subs_label")); assertEquals(0, count("seg_details_label"))
        assertTrue("the pill moved", width("seg_subs") > width("seg_details") * 1.5f)
        assertTrue(rule.onNodeWithTag("seg_subs", true).fetchSemanticsNode().config[SemanticsProperties.Selected])
    }
}
