/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.screens.library.ToolKanji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r33 item 26: one kanji per tool job, the same job the same mark everywhere. */
class GroupR33ToolKanjiTest {
    @Test fun everyMarkIsOneKanji() = ToolKanji.all.forEach { (tag, k) ->
        assertEquals("$tag: one character", 1, k.codePointCount(0, k.length))
        assertTrue("$tag: CJK ideograph", Character.UnicodeScript.of(k.codePointAt(0)) == Character.UnicodeScript.HAN)
    }

    @Test fun sameJobSameMark() {
        assertEquals(ToolKanji.of("site_history"), ToolKanji.of("lib_sc_history"))
        assertEquals(ToolKanji.of("site_search_toggle"), ToolKanji.of("ext_tool_search"))
        assertEquals(ToolKanji.of("site_help"), ToolKanji.of("ext_tool_help"))
    }
}
