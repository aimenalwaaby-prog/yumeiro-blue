/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.sources.hub.HubDiscover
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** R28 item 8: a shelf the main hub can't answer comes from the second host; both failing still reads as failed. */
class HubFallbackTest {
    private val asked = ArrayList<String>()
    private val oldFetch = HubDiscover.fetch

    @After fun reset() { HubDiscover.baseForTest = null; HubDiscover.fallbackForTest = null; HubDiscover.fetch = oldFetch; HubDiscover.clearCache() }

    private fun setUp(main: String?, second: String?) {
        HubDiscover.baseForTest = "https://main/v1/hub"
        HubDiscover.fallbackForTest = "https://second/v1/hub"
        HubDiscover.clearCache()
        HubDiscover.fetch = { url -> asked += url; if (url.startsWith("https://main")) main else second }
    }

    @Test fun mainMissingShelfFallsBack() = runBlocking {
        setUp(null, """{"items":[{"id":"movie:1","type":"movie","title":"A","year":2020}]}""")
        val p = HubDiscover.shelf("hot_today")
        assertEquals(1, p?.items?.size)
        assertEquals(listOf("https://main/v1/hub/catalog?shelf=hot_today&page=1", "https://second/v1/hub/catalog?shelf=hot_today&page=1"), asked)
    }

    @Test fun mainAnswersSecondNotAsked() = runBlocking {
        setUp("""{"items":[]}""", "x")
        HubDiscover.shelf("hot_today")
        assertEquals(1, asked.size)
    }

    @Test fun bothFail() = runBlocking {
        setUp(null, null)
        assertNull(HubDiscover.shelf("top_movies"))
    }
}
