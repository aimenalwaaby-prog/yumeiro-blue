/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r46

import dev.asfakul.yumeiro.ui.screens.video.PlayerFocusGuard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r46 TV: a remote key pressed while focus is behind the open player is held back and pulls focus into the player. */
class GroupR46PlayerFocusGuardTest {
    @After fun reset() { PlayerFocusGuard.open.value = false; PlayerFocusGuard.inside.value = false }

    @Test fun pullsOnlyWhenOpenAndOutside() {
        assertTrue(PlayerFocusGuard.shouldPull(open = true, inside = false, navKey = true))
        assertFalse(PlayerFocusGuard.shouldPull(open = true, inside = true, navKey = true))
        assertFalse(PlayerFocusGuard.shouldPull(open = false, inside = false, navKey = true))
        assertFalse(PlayerFocusGuard.shouldPull(open = true, inside = false, navKey = false))
    }

    @Test fun downAndItsUpAreHeldBackOnce() {
        PlayerFocusGuard.open.value = true; PlayerFocusGuard.inside.value = false
        val before = PlayerFocusGuard.ask.intValue
        assertTrue(PlayerFocusGuard.onKey(down = true, code = 20, navKey = true))
        assertEquals(before + 1, PlayerFocusGuard.ask.intValue)
        PlayerFocusGuard.inside.value = true
        assertTrue("the up of the held key is held too", PlayerFocusGuard.onKey(down = false, code = 20, navKey = true))
        assertFalse(PlayerFocusGuard.onKey(down = true, code = 20, navKey = true))
        assertFalse(PlayerFocusGuard.onKey(down = false, code = 20, navKey = true))
    }
}
