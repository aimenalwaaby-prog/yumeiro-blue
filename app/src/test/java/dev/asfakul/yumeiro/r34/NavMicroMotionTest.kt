/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.ui.components.NavCapsule
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r34 item 22: the bar's icons answer a touch (press dip, the shared yuPressScale) and the newly lit one pops once.
 * Both are small (a dip a finger can feel, not a jump) and both stop with reduced motion.
 */
class NavMicroMotionTest {
    private val src = File("src/main/java/dev/asfakul/yumeiro/ui/components/MTBottomBar.kt").readText()
    private val link = src.substringAfter("private fun NavLink(").substringBefore("/** Soft fades")

    @Test fun iconDipsAndPops() {
        assertTrue("the bar icon must use the shared press dip", link.contains("yuPressScale(source, NavCapsule.PRESS)"))
        assertTrue("the lit icon must pop", link.contains("pop.snapTo(NavCapsule.POP_FROM)"))
        assertTrue("press dip ${NavCapsule.PRESS} out of 0.8..0.95", NavCapsule.PRESS in 0.8f..0.95f)
        assertTrue("pop start ${NavCapsule.POP_FROM} out of 0.75..0.95", NavCapsule.POP_FROM in 0.75f..0.95f)
    }

    @Test fun popRespectsReducedMotion() {
        assertTrue("the pop must not run with reduced motion", link.contains("selected && !wasSelected[0] && !reduced"))
    }
}
