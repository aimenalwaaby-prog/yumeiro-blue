/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.DialogTone
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.YU_SHEET_TAG
import dev.asfakul.yumeiro.ui.components.YuMenu
import dev.asfakul.yumeiro.ui.components.YuMenuItem
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** r31 §2: confirms, alerts and menus all open as the one Yumeiro bottom sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31SheetTest {
    @get:Rule val rule = createComposeRule()

    @Test fun a_tsukiDialogOpensAsTheSheetAndKeepsItsButtons() {
        var open by mutableStateOf(true)
        var confirmed = 0
        rule.setContent {
            MTPlayerTheme {
                if (open) TsukiDialog(
                    onDismissRequest = { open = false },
                    title = { Text("Delete list?") },
                    text = { Text("This removes 3 titles.") },
                    confirmButton = { TextButton(onClick = { confirmed++; open = false }) { Text("Delete") } },
                    dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
                    tone = DialogTone.DANGER,
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(YU_SHEET_TAG).assertExists()
        rule.onNodeWithText("Delete list?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()
        assertEquals(1, confirmed)
        assertEquals(0, rule.onAllNodesWithTag(YU_SHEET_TAG).fetchSemanticsNodes().size)
    }

    @Test fun b_menuOpensAsSheetWithFullWidthRows() {
        var expanded by mutableStateOf(false)
        var picked = ""
        rule.setContent {
            MTPlayerTheme {
                Box {
                    YuMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        YuMenuItem(text = { Text("Rename") }, onClick = { picked = "rename"; expanded = false }, modifier = Modifier.testTag("m_rename"))
                        YuMenuItem(text = { Text("Delete") }, onClick = { picked = "delete"; expanded = false })
                    }
                }
            }
        }
        assertEquals("closed menu draws nothing", 0, rule.onAllNodesWithTag(YU_SHEET_TAG).fetchSemanticsNodes().size)
        expanded = true
        rule.waitForIdle()
        rule.onNodeWithTag(YU_SHEET_TAG).assertExists()
        val row = rule.onNodeWithTag("m_rename").getUnclippedBoundsInRoot()
        assertTrue("menu rows span the sheet (DropdownMenuItem capped at 280dp): ${row.right - row.left}", row.right - row.left > 300.dp)
        assertTrue("thumb-sized rows", row.bottom - row.top >= 56.dp)
        rule.onNodeWithText("Rename").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals("rename", picked)
        assertEquals("menu slides out and leaves", 0, rule.onAllNodesWithTag(YU_SHEET_TAG).fetchSemanticsNodes().size)
    }
}
