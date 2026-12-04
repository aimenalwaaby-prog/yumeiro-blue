/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CQ-125/126: the off-screen Hikari renderer only loads or follows http(s) pages. */
class HikariHostTest {
    @Test fun onlyWebPagesAreRendered() {
        assertTrue(HikariHost.isWebUrl("https://example.org/page"))
        assertTrue(HikariHost.isWebUrl("HTTP://example.org"))
        listOf(
            "file:///data/data/dev.asfakul.yumeiro/shared_prefs/a.xml", "content://dev.asfakul.yumeiro.files/x",
            "intent://scan/#Intent;scheme=zxing;end", "javascript:alert(1)", "data:text/html,<b>x</b>", "",
        ).forEach { assertFalse(it, HikariHost.isWebUrl(it)) }
    }
}
