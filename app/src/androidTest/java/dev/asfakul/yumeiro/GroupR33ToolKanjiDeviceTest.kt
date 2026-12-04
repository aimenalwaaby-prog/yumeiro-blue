/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import dev.asfakul.yumeiro.ui.screens.library.LibraryShortcut
import dev.asfakul.yumeiro.ui.screens.library.ToolsSheet
import dev.asfakul.yumeiro.ui.screens.library.libraryShortcuts
import dev.asfakul.yumeiro.ui.screens.online.ExtensionToolsSheet
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33 item 26 "Japanese decoration behind tool icons (Library Tools and similar), Yumeiro Space style".
 *  a every Library tools seal has its kanji stamped behind the glyph;
 *  b the same on the Website tools sheet;
 *  c every row of the Extensions tools sheet has the seal with its kanji.
 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class GroupR33ToolKanjiDeviceTest {
    @get:Rule val rule = createComposeRule()
    private fun result(id: String, ok: Boolean, note: String) = Log.i("YuR33Kanji", "R33KANJI_RESULT_$id ${if (ok) "PASS" else "FAIL"} $note")
    private fun stamped(tag: String) =
        rule.onAllNodes(hasTestTag("seal_kanji") and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun a_libraryToolsSeals() {
        rule.setContent { MTPlayerTheme { ToolsSheet("Library tools", "library_tools_sheet", libraryShortcuts(false, {}, {}, {}, {}, {}, {}, {}, {}, {}), {}) } }
        rule.waitForIdle()
        val tags = listOf("lib_sc_videos", "lib_sc_reading", "lib_eq_card", "add_playlist_button", "banner_rescan_button", "lib_sc_history", "lib_sc_downloads", "lib_sc_together", "lib_sc_tracking")
        val missing = tags.filterNot { stamped(it) }
        result("A", missing.isEmpty(), "missing=$missing")
        assertTrue("Library tools without a kanji: $missing", missing.isEmpty())
    }

    @Test fun b_websiteToolsSeals() {
        val tags = listOf("site_search_toggle", "site_add_open", "site_history", "site_vault", "site_settings", "site_help")
        rule.setContent { MTPlayerTheme { ToolsSheet("Website tools", "site_tools_sheet", tags.map { LibraryShortcut(it, Icons.Default.Search, Color(0xFF2D7BFF), Color(0xFF5CC8FF), it, onClick = {}) }, {}) } }
        rule.waitForIdle()
        val missing = tags.filterNot { stamped(it) }
        result("B", missing.isEmpty(), "missing=$missing")
        assertTrue("Website tools without a kanji: $missing", missing.isEmpty())
    }

    @Test fun c_extensionToolsRows() {
        rule.setContent { MTPlayerTheme { ExtensionToolsSheet({}, 0, {}, {}, {}, {}, {}, {}, {}, {}) } }
        rule.waitForIdle()
        val tags = listOf("ext_tool_search", "ext_tool_filter", "ext_tool_providers", "ext_tool_repos", "ext_tool_add", "ext_tool_help")
        val missing = tags.filterNot { stamped(it) }
        result("C", missing.isEmpty(), "missing=$missing")
        assertTrue("Extensions tools without a kanji: $missing", missing.isEmpty())
    }
}
