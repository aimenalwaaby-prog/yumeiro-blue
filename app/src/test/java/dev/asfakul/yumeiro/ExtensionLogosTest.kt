/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** R28 item 22: extension icon first, then the provider site's icon, else nothing (letter). */
class ExtensionLogosTest {
    @Test fun extensionIconWins() {
        assertEquals("https://repo.example/icons/a-64.png", ExtensionLogos.pick("https://repo.example/icons/a-%size%.png", "https://site.example/anime"))
    }
    @Test fun providerSiteIconWhenTheExtensionHasNone() {
        assertEquals("https://site.example/favicon.ico", ExtensionLogos.pick(null, "https://site.example/anime/home"))
        assertEquals("https://site.example/favicon.ico", ExtensionLogos.pick("  ", "https://site.example"))
        assertEquals("http://10.0.2.2:8080/favicon.ico", ExtensionLogos.pick("data:xyz", "http://10.0.2.2:8080/x"))
    }
    @Test fun nothingUsable() {
        assertNull(ExtensionLogos.pick(null, null))
        assertNull(ExtensionLogos.pick("file:///x.png", "not a url"))
        assertNull(ExtensionLogos.pick(null, "https://"))
    }
}
