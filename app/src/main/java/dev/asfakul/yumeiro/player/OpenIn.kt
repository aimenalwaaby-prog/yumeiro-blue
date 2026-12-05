/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import android.net.Uri
import dev.asfakul.yumeiro.stream.StreamRequest

/**
 * r34 item 2: the rules behind the player's "Open in" menu (VLC, mpv, MX, Just Player, a browser, another app).
 *
 * Root cause of "VLC / Browser fails on website video and sometimes streams": the player registers the resolved
 * request (with its Referer, cookies, User-Agent) under the link it was OPENED with, but the hand-off looked it up
 * under the URL that is PLAYING (the resolved one). Website videos and redirected streams always differ, so the
 * other app got the bare URL and the server refused it. [request] checks both. Pure parts are unit tested
 * (OpenInRulesTest).
 */
object OpenIn {
    /** What the user picked in the sheet; null means "follow Settings → Default player". */
    sealed interface Pick {
        data class App(val app: ExternalPlayers.App) : Pick
        data object Chooser : Pick
    }

    /** The resolved request for a playing item: by the opened link first, then by the playing URL. */
    fun request(openedUri: String, playingUri: String, lookup: (String) -> StreamRequest?): StreamRequest? =
        lookup(openedUri) ?: lookup(playingUri)

    /** Headers the other app needs (User-Agent + Referer/Origin/Cookie + custom ones). */
    fun headers(req: StreamRequest?): Map<String, String> = buildMap {
        req?.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
        req?.requestHeaders()?.let { putAll(it) }
    }

    private fun isWeb(u: String?) = u != null && (u.startsWith("http://", true) || u.startsWith("https://", true)) && !isLoopback(u)

    fun isLoopback(u: String): Boolean = runCatching { Uri.parse(u).host }.getOrNull().let { h -> h == "127.0.0.1" || h == "localhost" || h == "::1" }

    /**
     * The address a browser should open: the web page the video was found on when known (a browser can't send the
     * Referer a bare video link needs), else the web link itself. Null for device files and local proxies.
     */
    fun browserUrl(openedUri: String, req: StreamRequest?): String? =
        req?.pageUrl?.takeIf { isWeb(it) } ?: openedUri.takeIf { isWeb(it) } ?: req?.url?.takeIf { isWeb(it) }

    /** A link another app can read: device files go through the app's FileProvider; everything else as is. */
    fun shareable(context: Context, uri: Uri): Uri {
        if (uri.scheme != "file") return uri
        val f = java.io.File(uri.path ?: return uri)
        return runCatching { androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", f) }.getOrDefault(uri)
    }
}
