/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r34 item 2: sideways opens full screen, upright leaves it; a button press waits until the phone agrees. */
class AutoRotateRuleTest {
    @Test fun sidewaysEntersUprightLeaves() {
        assertEquals(true, PlayerOrientationRule.autoRotate(90, fullscreen = false, armed = true, verticalVideo = false))
        assertEquals(true, PlayerOrientationRule.autoRotate(270, fullscreen = false, armed = true, verticalVideo = false))
        assertEquals(false, PlayerOrientationRule.autoRotate(0, fullscreen = true, armed = true, verticalVideo = false))
        assertEquals(false, PlayerOrientationRule.autoRotate(350, fullscreen = true, armed = true, verticalVideo = false))
    }

    @Test fun nothingInBetweenOrWhenDisarmedOrVertical() {
        assertNull(PlayerOrientationRule.autoRotate(45, fullscreen = false, armed = true, verticalVideo = false))
        assertNull(PlayerOrientationRule.autoRotate(90, fullscreen = false, armed = false, verticalVideo = false))
        assertNull(PlayerOrientationRule.autoRotate(0, fullscreen = true, armed = true, verticalVideo = true))
        assertNull(PlayerOrientationRule.autoRotate(-1, fullscreen = true, armed = true, verticalVideo = false))
        assertNull(PlayerOrientationRule.autoRotate(90, fullscreen = true, armed = true, verticalVideo = false))
    }

    @Test fun agreesRearmsOnlyWhenPhoneMatches() {
        assertFalse(PlayerOrientationRule.agrees(0, fullscreen = true))
        assertTrue(PlayerOrientationRule.agrees(90, fullscreen = true))
        assertTrue(PlayerOrientationRule.agrees(10, fullscreen = false))
        assertFalse(PlayerOrientationRule.agrees(45, fullscreen = false))
    }
}
