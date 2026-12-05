/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r34 item 15: Language is a page of its own on Settings home, found by its name in many languages. */
class LanguageSettingTest {
    private fun firstHit(q: String) = SettingsCatalog.search(q).firstOrNull()?.name

    @Test fun languageIsItsOwnPageInProfileAndFeel() {
        val page = SettingsCatalog.Category.entries.firstOrNull { it.name == "LANGUAGE" }
        assertTrue("no Language page in Settings", page != null)
        assertEquals("PROFILE", page!!.group.name)
        assertEquals(null, page.route)
    }

    @Test fun searchFindsItInSeveralLanguages() {
        for (q in listOf("language", "Bangla", "ভাষা", "idioma", "locale", "Device language")) assertEquals("search \"$q\"", "LANGUAGE", firstHit(q))
    }
}
