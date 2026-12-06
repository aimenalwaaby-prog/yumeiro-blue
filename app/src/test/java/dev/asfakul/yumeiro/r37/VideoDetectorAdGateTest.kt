/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.online.web.AdGate
import dev.asfakul.yumeiro.online.web.AdShield
import dev.asfakul.yumeiro.online.web.BrowserUa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r37 item 29: what the website video detector needs on hamyra.xyz (ad-gated player) and cinefreak.net (WebView-shy player). */
class VideoDetectorAdGateTest {
    @Test fun webViewMarkersAreRemovedAndTheRestKept() {
        val stock = "Mozilla/5.0 (Linux; Android 14; Pixel 7 Build/UQ1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (Linux; Android 14; Pixel 7 Build/UQ1A) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36",
            BrowserUa.plain(stock),
        )
        val chrome = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131 Mobile Safari/537.36"
        assertEquals("a plain Chrome agent stays as it is", chrome, BrowserUa.plain(chrome))
        assertEquals(null, BrowserUa.plain(null))
    }

    @Test fun onlyATappedBlockedWindowGetsASink() {
        assertTrue(AdGate.sinks(blocked = true, gesture = true))
        assertFalse("an automatic pop-up stays plainly blocked", AdGate.sinks(blocked = true, gesture = false))
        assertFalse(AdGate.sinks(blocked = false, gesture = true))
    }

    @Test fun shieldsHandTheTappedPageAStandInWindow() {
        val js = AdShield.DOCUMENT_START_JS
        assertTrue("the shield defines the stand-in", "var yuSink=" in js && "var yuBack=" in js)
        assertTrue("window.open answers with it only right after a tap", "Date.now()-tapAt<1500)return yuSink(u)" in js)
        assertTrue("the visitor-is-back events", "visibilitychange" in AdGate.SINK_FN && "'focus'" in AdGate.SINK_FN)
        assertTrue(AdGate.RETURN_JS.startsWith("(function(){") && AdGate.RETURN_JS.endsWith("yuBack();})()"))
    }
}
