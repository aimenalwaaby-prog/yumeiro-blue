/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.player.StartRotation.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class R28StartRotationTest {
    private fun run(auto: Boolean, sw: Boolean, ext: Boolean): List<Step> {
        val done = mutableListOf<Step>()
        while (true) { val s = StartRotation.next(done, auto, sw, ext); done += s; if (s == Step.GIVE_UP || s == Step.OTHER_PLAYER) return done }
    }

    @Test fun rotatesPlayerTypesThenOffersAnotherApp() {
        assertEquals(listOf(Step.REOPEN, Step.SOFTWARE_DECODER, Step.OTHER_PLAYER), run(auto = true, sw = false, ext = true))
        assertEquals(listOf(Step.REOPEN, Step.OTHER_PLAYER), run(auto = false, sw = false, ext = true))
        assertEquals(listOf(Step.REOPEN, Step.GIVE_UP), run(auto = true, sw = true, ext = false))
    }
}
