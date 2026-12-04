/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r33 item 29 (TV run 47289359732): Back from Stream Details showed the hidden category chips again and the
 * feed moved 48 dp down. A chip bar state kept across navigation only shows the bar for a new category.
 */
class HideOnScrollKeyTest {
    @Test fun comingBackWithTheSameCategoryKeepsTheBarAsItWas() {
        val s = HideOnScrollState()
        assertTrue("the first composition counts as new", s.keyChanged(null, true))
        assertFalse("the page came back with the same category", s.keyChanged(null, true))
        assertTrue("a new category shows the bar", s.keyChanged("Drama", true))
        assertFalse(s.keyChanged("Drama", true))
        assertTrue("switching the bar on again shows it", s.keyChanged("Drama", false))
    }
}
