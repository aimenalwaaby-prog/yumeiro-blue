/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.online.YumixDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r34: a saved Yumix pick whose extension is missing at launch is kept aside, never overwritten with All. */
class YumixPickKeptTest {
    @Test fun missingExtensionKeepsThePickAside() {
        val opened = YumixDefaults.openOn("Alpha", installed = listOf("Beta"), ready = true, defaults = emptySet())
        assertNull("opens on All for now", opened)
        assertEquals("but the pick is kept", "Alpha", YumixDefaults.keptAside("Alpha", opened))
    }

    @Test fun nothingKeptWhenItOpensOrNothingSaved() {
        assertNull(YumixDefaults.keptAside("Alpha", "Alpha"))
        assertNull(YumixDefaults.keptAside(null, null))
    }
}
