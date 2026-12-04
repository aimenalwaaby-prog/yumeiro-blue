/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.ui.components.ScrollMemory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r33b: the app opens at the very top, not on Continue watching (owner, 4 Dec). */
class GroupR33ReopenTopTest {
    @Test fun rowsInsertedAboveTheTopRowSendTheListBackToTheTop() {
        // Continue watching drew first at the top; the hero and the cards arrived above it.
        assertTrue(ScrollMemory.pushedFromTop(Triple(0, 0, "continue"), nowIndex = 2, nowKey = "continue"))
    }

    @Test fun aRealScrollIsLeftAlone() {
        // The person (or the app) scrolled: a different first item, or the list was not at the top.
        assertFalse(ScrollMemory.pushedFromTop(Triple(0, 0, "hero"), nowIndex = 3, nowKey = "latest"))
        assertFalse(ScrollMemory.pushedFromTop(null, nowIndex = 2, nowKey = "continue"))
        assertFalse(ScrollMemory.pushedFromTop(Triple(0, 40, "continue"), nowIndex = 2, nowKey = "continue"))
        assertFalse(ScrollMemory.pushedFromTop(Triple(0, 0, null), nowIndex = 2, nowKey = null))
        assertFalse(ScrollMemory.pushedFromTop(Triple(0, 0, "hero"), nowIndex = 0, nowKey = "hero"))
    }

    @Test fun aFreshStartForgetsTheOldSpots() {
        ScrollMemory.put("online_home:", 12, 300)
        ScrollMemory.onFreshStart()
        assertNull(ScrollMemory.get("online_home:"))
    }

    @Test fun mainActivityForgetsTheSpotsOnANewStart() {
        val src = listOf("src/main/java/dev/asfakul/yumeiro/MainActivity.kt", "app/src/main/java/dev/asfakul/yumeiro/MainActivity.kt")
            .map(::File).first { it.exists() }.readText()
        assertTrue(src.contains("if (savedInstanceState == null) dev.asfakul.yumeiro.ui.components.ScrollMemory.onFreshStart()"))
    }
}
