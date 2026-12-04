/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.online.MarketProbe
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.RemoteExtension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R28 item 3: which uninstalled market extensions are worth a look, and when. */
class R28MarketProbeTest {
    private fun r(n: String, types: List<String>, verified: Boolean = false, score: Double = 0.0, status: Int = 1, api: Int = 1) =
        RemoteExtension(internalName = n, name = n, url = "https://x/$n.cs3", version = 1, apiVersion = api, status = status, tvTypes = types,
            repoUrl = "https://x/repo.json", repoName = "X", verified = verified, score = score)

    @Test fun picksVideoSourcesNotInstalledCheckedFirst() {
        val all = listOf(
            r("Anime1", listOf("Anime"), score = 9.0),
            r("Checked", listOf("Anime", "TvSeries"), verified = true, score = 1.0),
            r("Installed", listOf("Anime"), verified = true, score = 99.0),
            r("Down", listOf("Anime"), status = 0, score = 50.0),
            r("TooNew", listOf("Anime"), api = 99, score = 50.0),
            r("Manga", listOf("Manga"), score = 80.0),
            r("Adult", listOf("NSFW"), score = 70.0),
            r("Films", listOf("Movie"), score = 60.0),
        )
        val picks = MarketProbe.pick(all, setOf("Installed"), series = true, adult = false, apiVersion = 1)
        assertEquals(listOf("Checked", "Anime1"), picks.map { it.name })
        val films = MarketProbe.pick(all, emptySet(), series = false, adult = false, apiVersion = 1, cap = 10)
        assertTrue("a film source is asked for a film", "Films" in films.map { it.name })
        assertFalse("a films-only source is not asked for a series", "Films" in picks.map { it.name })
        assertTrue("18+ only for an 18+ title", "Adult" in MarketProbe.pick(all, emptySet(), null, adult = true, apiVersion = 1, cap = 10).map { it.name })
        assertEquals(1, MarketProbe.pick(all, emptySet(), true, false, 1, cap = 1).size)
    }

    @Test fun looksOutsideOnlyWhenNothingPlaysInTime() {
        assertFalse(MarketProbe.due(MarketProbe.AFTER_MS - 1, false, OtherSources.Mode.PARALLEL))
        assertTrue(MarketProbe.due(MarketProbe.AFTER_MS, false, OtherSources.Mode.WHEN_NEEDED))
        assertFalse("a picture already plays", MarketProbe.due(60_000, true, OtherSources.Mode.PARALLEL))
        assertFalse("other extensions turned off", MarketProbe.due(60_000, false, OtherSources.Mode.OFF))
    }
}
