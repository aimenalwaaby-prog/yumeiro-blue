/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.ui.screens.watch.WatchServer
import dev.asfakul.yumeiro.ui.screens.watch.extensionSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r44 N6 (owner): Dub / Sub → extension → its sources; the extension the title came from is always first. */
class GroupR44SourceTreeTest {
    private fun s(n: String, ext: String?, sel: Boolean = false) = WatchServer(n, sel, "t", extension = ext) {}

    @Test fun originFirstEvenWithoutSources() {
        val g = extensionSources(listOf(s("a", "Other"), s("b", "Third", sel = true), s("c", "Other")), "TamilBlasters")
        assertEquals(listOf("TamilBlasters", "Other", "Third"), g.map { it.name })
        assertTrue(g[0].isOrigin && g[0].servers.isEmpty())
        assertEquals(listOf("a", "c"), g[1].servers.map { it.label })
        assertTrue("the playing source stays in its extension", g[2].servers.single().selected)
    }

    @Test fun ownSourcesSitUnderTheOrigin() {
        val g = extensionSources(listOf(s("own1", null), s("x", "Other"), s("own2", ""), s("own3", "TamilBlasters")), "TamilBlasters")
        assertEquals(listOf("TamilBlasters", "Other"), g.map { it.name })
        assertEquals(listOf("own1", "own2", "own3"), g[0].servers.map { it.label })
    }
}
