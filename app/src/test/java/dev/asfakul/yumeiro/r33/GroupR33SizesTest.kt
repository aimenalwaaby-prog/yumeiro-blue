/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.PageTitleStyle
import dev.asfakul.yumeiro.ui.theme.SectionTitleStyle
import dev.asfakul.yumeiro.ui.theme.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r33 item 25: the size audit — one step under AnymeX / Zangetsu, one even ladder from display down to labels. */
class GroupR33SizesTest {
    @Test fun titlesAndLabelsOneStepUnderTheBenchmark() {
        assertEquals(17.sp, Typography.titleLarge.fontSize)
        assertEquals(14.sp, Typography.titleMedium.fontSize)
        assertEquals(13.sp, Typography.labelLarge.fontSize)
        assertEquals(20.sp, PageTitleStyle.fontSize)
        assertEquals(15.sp, SectionTitleStyle.fontSize)
    }

    @Test fun bodyTextStaysReadable() {
        assertEquals(15.sp, Typography.bodyLarge.fontSize)
        assertEquals(14.sp, Typography.bodyMedium.fontSize)
        assertEquals(12.sp, Typography.bodySmall.fontSize)
    }

    @Test fun oneLadderNoInversions() {
        val ladder = listOf(Typography.displaySmall, Typography.headlineLarge, Typography.headlineMedium, Typography.headlineSmall,
            Typography.titleMedium, Typography.titleSmall, Typography.labelMedium, Typography.labelSmall).map { it.fontSize.value }
        assertTrue("sizes go down: $ladder", ladder.zipWithNext().all { (a, b) -> a >= b })
        listOf(Typography.displaySmall, Typography.headlineLarge, Typography.titleLarge, Typography.titleMedium, Typography.labelLarge).forEach {
            assertTrue("line height above size", it.lineHeight.value > it.fontSize.value)
        }
    }
}
