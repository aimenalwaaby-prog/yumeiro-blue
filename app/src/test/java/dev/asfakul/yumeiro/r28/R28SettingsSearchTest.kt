/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R28 item 17: Settings search names the setting itself and keeps the page results it had. */
class R28SettingsSearchTest {
    @Test fun `a full setting name is the first hit and points at its page`() {
        val h = SettingsCatalog.searchSettings("Clear search history").first()
        assertEquals(Category.PRIVACY, h.category)
        assertEquals("Clear search history", h.setting)
    }

    @Test fun `every catalog setting finds itself`() {
        val misses = Category.entries.flatMap { c -> c.settings.map { c to it } }
            .filter { (c, name) -> SettingsCatalog.searchSettings(name).none { it.category == c && it.setting == name } }
        assertTrue("missing: $misses", misses.isEmpty())
    }

    @Test fun `page names still find the page`() {
        assertTrue(SettingsCatalog.searchSettings("Network").any { it.category == Category.NETWORK && it.setting == null })
    }

    @Test fun `blank finds nothing and results are capped`() {
        assertTrue(SettingsCatalog.searchSettings("  ").isEmpty())
        assertTrue(SettingsCatalog.searchSettings("e").size <= 24)
    }
}
