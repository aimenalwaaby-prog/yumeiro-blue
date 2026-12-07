/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

/**
 * r37 item 29: the WebView's stock user agent carries two "embedded app" markers (`; wv` and `Version/4.0`). Video
 * players on ad-heavy sites (cinefreak.net's player, Cloudflare checks) treat such a visitor as an app grabbing the
 * stream and hold the video back. The browser and the stream finder present the same Chrome without the markers.
 */
object BrowserUa {
    /** [ua] without the WebView markers; the rest (Android version, device, Chrome version) is kept. Pure. */
    fun plain(ua: String?): String? {
        val s = ua?.takeIf { it.isNotBlank() } ?: return ua
        return s.replace("; wv)", ")").replace("; wv;", ";").replace(" Version/4.0 ", " ").replace(" Version/4.0", "")
    }
}
