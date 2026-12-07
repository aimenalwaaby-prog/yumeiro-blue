/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.image

import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageResult

/**
 * r37 item 11: YouTube thumbnails in full resolution everywhere.
 *
 * Search, feeds and history hand out small or cropped thumbnails (mqdefault 320×180, hqdefault 480×360 with black
 * bars, hq720 with a size-limited signature). Every image the app loads goes through [Upgrade]: a video thumbnail
 * is asked for as maxresdefault (1280×720) first, then the plain hq720, then the original address. Videos without
 * a maxres frame (YouTube answers 404) are remembered, so the next card skips straight to hq720. Shorts' vertical
 * frames (oar*, frame*) stay as they are. YouTube Music art (googleusercontent "=wN-hN") is asked for at 1080 px.
 * Coil still decodes to the size of the card, so memory use does not grow.
 */
object YtThumbs {
    private val VIDEO = Regex("^https?://i\\d?\\.ytimg\\.com/(vi|vi_webp)/([A-Za-z0-9_-]{6,})/([A-Za-z0-9_]+)\\.(jpg|webp)(\\?.*)?$")
    private val ART = Regex("=w(\\d+)-h(\\d+)")
    private const val ART_PX = 1080

    private val noMaxres = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 2_000
    }

    /** Pure: the addresses to try for [url], best first (just [url] when it can't be improved). */
    fun candidates(url: String): List<String> {
        VIDEO.matchEntire(url)?.let { m ->
            val id = m.groupValues[2]
            val name = m.groupValues[3]
            if (name.startsWith("oar") || name.startsWith("frame")) return listOf(url)
            if (name == "maxresdefault") return listOf(url, "https://i.ytimg.com/vi/$id/hq720.jpg").distinct()
            val skipMax = synchronized(noMaxres) { noMaxres[id] == true }
            val out = ArrayList<String>(3)
            if (!skipMax) out += "https://i.ytimg.com/vi/$id/maxresdefault.jpg"
            out += "https://i.ytimg.com/vi/$id/hq720.jpg"
            out += url
            return out.distinct()
        }
        if ((url.contains("googleusercontent.com") || url.contains("ggpht.com")) && ART.containsMatchIn(url)) {
            val m = ART.find(url)!!
            val w = m.groupValues[1].toIntOrNull() ?: 0
            val h = m.groupValues[2].toIntOrNull() ?: 0
            if (w < ART_PX && h < ART_PX && w > 0 && h > 0) {
                val scale = ART_PX.toFloat() / maxOf(w, h)
                val big = url.replaceRange(m.range, "=w${(w * scale).toInt()}-h${(h * scale).toInt()}")
                return listOf(big, url)
            }
        }
        return listOf(url)
    }

    /** The video id of a ytimg thumbnail address. */
    internal fun idOf(url: String): String? = VIDEO.matchEntire(url)?.groupValues?.get(2)

    internal fun rememberNoMaxres(id: String) { synchronized(noMaxres) { noMaxres[id] = true } }

    internal fun resetForTest() { synchronized(noMaxres) { noMaxres.clear() } }

    class Upgrade : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
            val req = chain.request
            val url = (req.data as? String) ?: (req.data as? android.net.Uri)?.toString()?.takeIf { it.startsWith("http") }
                ?: return chain.proceed(req)
            val tries = candidates(url)
            if (tries.size == 1 && tries[0] == url) return chain.proceed(req)
            var last: ImageResult? = null
            for ((i, u) in tries.withIndex()) {
                val r = chain.proceed(if (u == url && req.data is String) req else req.newBuilder().data(u).build())
                if (r !is ErrorResult) return r
                last = r
                // Only a real "not here" is remembered (offline / timeouts are not).
                val code = ((r as ErrorResult).throwable as? coil.network.HttpException)?.response?.code
                if (i == 0 && code == 404 && u.endsWith("/maxresdefault.jpg")) idOf(u)?.let(::rememberNoMaxres)
            }
            return last ?: chain.proceed(req)
        }
    }
}
