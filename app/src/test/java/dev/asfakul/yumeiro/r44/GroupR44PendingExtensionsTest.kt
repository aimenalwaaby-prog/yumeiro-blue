/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.online.ExtensionManager.LoadInfo
import dev.asfakul.yumeiro.ui.screens.online.YumixFeed
import org.junit.Assert.assertEquals
import org.junit.Test

/** r44 N2: "Show videos from" names installed extensions that are still loading or failed. */
class GroupR44PendingExtensionsTest {
    private val list = listOf(
        Triple("Loaded", LoadInfo(listOf("LoadedProv"), loaded = true), listOf("Anime")),
        Triple("Waiting", null, listOf("Anime")),
        Triple("Broken", LoadInfo(error = "dex"), listOf("Movie")),
        Triple("Spicy", null, listOf("NSFW")),
        Triple("InFeed", null, emptyList()),
    )

    @Test fun whileLoading() {
        val p = YumixFeed.pendingExtensions(false, list, setOf("InFeed", "LoadedProv"), hideAdult = true)
        assertEquals(mapOf("Waiting" to false, "Broken" to true), p)
    }

    @Test fun adultShownWhenAllowed() {
        val p = YumixFeed.pendingExtensions(false, list, emptySet(), hideAdult = false)
        assertEquals(setOf("Waiting", "Broken", "Spicy", "InFeed"), p.keys)
    }

    @Test fun afterLoadingOnlyFailuresStay() {
        assertEquals(mapOf("Broken" to true), YumixFeed.pendingExtensions(true, list, setOf("LoadedProv"), hideAdult = true))
    }
}
