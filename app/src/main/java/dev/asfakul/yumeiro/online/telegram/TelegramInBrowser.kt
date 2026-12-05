/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram

/**
 * r34 item 3: Telegram inside the stream browser (the page finder).
 *
 * Why it failed while the Telegram page played: the browser treated a Telegram post as any web page. (1) A post whose
 * video Telegram keeps off the web preview ("Media is too big") has no `<video>` at all, so nothing was found; (2) a
 * preview video was played with the browser's cookies/headers and no refresher, so its temporary address died after
 * a while; (3) Telegram Web (web.telegram.org) streams through its own service worker: addresses like `/k/stream/…`
 * or `/a/progressive/…` exist only inside that page, so the player always got an error.
 *
 * Now a post link in the browser goes the native way (StreamResolver: the web preview with its refresher, or the
 * signed-in account for withheld videos), and service-worker addresses are never offered as streams. Pure; unit tested
 * in TelegramInBrowserTest.
 */
object TelegramInBrowser {
    /** The public post this browser address shows, or null (t.me/name/123, t.me/s/name/123, ?single, ?embed). */
    fun post(url: String?): TelegramPublic.Post? {
        if (url.isNullOrBlank() || "://" !in url) return null
        return TelegramPublic.parse(url.substringBefore('#')) as? TelegramPublic.Post
    }

    /** The canonical link the resolver takes for [p]. */
    fun link(p: TelegramPublic.Post) = "https://t.me/${p.channel}/${p.id}"

    /** An address Telegram Web serves from its service worker: it can't be fetched outside that page. */
    fun isWebVirtual(url: String): Boolean {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val host = u.host?.lowercase() ?: return false
        if (host != "web.telegram.org" && !host.endsWith(".web.telegram.org")) return false
        val path = u.rawPath.orEmpty().lowercase()
        return VIRTUAL.any { it in path }
    }

    fun isTelegramWeb(url: String?): Boolean =
        url != null && runCatching { java.net.URI(url).host?.lowercase() }.getOrNull().let { it == "web.telegram.org" || it?.endsWith(".web.telegram.org") == true }

    private val VIRTUAL = listOf("/stream/", "/progressive/", "/hls/", "/hls_stream", "/download/")
}
