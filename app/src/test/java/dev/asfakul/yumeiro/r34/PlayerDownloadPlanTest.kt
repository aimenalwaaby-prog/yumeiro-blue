/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.online.OnlineEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r34 item 18: the player's Download asks which episodes (the current season first), never the whole show at once. */
class PlayerDownloadPlanTest {
    private fun ep(s: Int?, e: Int) = OnlineEpisode("d$s-$e", "E$e", s, e, null, null, null)
    private val show = listOf(ep(1, 1), ep(1, 2), ep(2, 1), ep(2, 2), ep(2, 3))

    @Test fun currentSeasonWithItsIndicesIntoTheShow() {
        val plan = PlayerDownload.plan(show, 3)
        assertEquals(listOf(2, 3, 4), plan.season.map { it.index })
        assertEquals(2, plan.seasonNo)
    }

    @Test fun oneSeasonOrUnnumberedIsTheWholeList() {
        val one = listOf(ep(1, 1), ep(1, 2))
        assertEquals(listOf(0, 1), PlayerDownload.plan(one, 0).season.map { it.index })
        assertEquals(null, PlayerDownload.plan(one, 0).seasonNo)
        assertEquals(null, PlayerDownload.plan(listOf(ep(null, 1), ep(null, 2)), 1).seasonNo)
    }

    @Test fun seriesGetTheSheetMoviesDoNot() {
        assertTrue(PlayerDownload.wantsSheet(show))
        assertFalse(PlayerDownload.wantsSheet(listOf(ep(null, 1))))
        assertFalse(PlayerDownload.wantsSheet(emptyList()))
    }
}
