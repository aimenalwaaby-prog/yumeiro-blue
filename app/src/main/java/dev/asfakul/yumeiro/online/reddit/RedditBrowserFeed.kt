/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.asfakul.yumeiro.online.web.SafeWebView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * r37 item 20: "Couldn't load Reddit right now." Reddit's edge refuses plain HTTP clients from many networks
 * (403 "Blocked", 429 at once, old.reddit → login), while the same feed opens in a browser. When every host refused
 * the feed, it is read once more in an off-screen browser engine (Yumeiro's own WebView, with the person's Reddit
 * cookies), which Reddit answers like the site. The page is untrusted: hardened, no bridge, Reddit-only navigation.
 */
object RedditBrowserFeed {
    private const val READ_XML = "(function(){try{return new XMLSerializer().serializeToString(document)}catch(e){return document.documentElement.outerHTML}})()"

    /** Only reddit.com addresses (and its feeds) may load here. */
    internal fun allowed(url: String): Boolean = runCatching {
        val u = java.net.URI(url)
        (u.scheme == "https" || u.scheme == "http") && (u.host == "reddit.com" || u.host.orEmpty().endsWith(".reddit.com") ||
            url.startsWith(RedditWeb.base.trimEnd('/') + "/"))
    }.getOrDefault(false)

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun load(context: Context, url: String, timeoutMs: Long = 15_000): List<RedditFeed.Post>? {
        if (!allowed(url)) return null
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        var view: WebView? = null
        return try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    main.post {
                        val wv = runCatching { WebView(app) }.getOrNull() ?: run { if (cont.isActive) cont.resume(null); return@post }
                        view = wv
                        SafeWebView.harden(wv)
                        wv.settings.allowFileAccess = false
                        wv.settings.allowContentAccess = false
                        wv.settings.javaScriptEnabled = true
                        wv.settings.domStorageEnabled = true
                        fun poll(n: Int) {
                            if (!cont.isActive) return
                            wv.evaluateJavascript(READ_XML) { raw ->
                                val text = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
                                val posts = if (text.contains("<entry")) runCatching { RedditFeed.parse(text.substring(text.indexOf("<feed").coerceAtLeast(0))) }.getOrNull() else null
                                when {
                                    !posts.isNullOrEmpty() -> if (cont.isActive) cont.resume(posts)
                                    n < 12 -> main.postDelayed({ poll(n + 1) }, 800)
                                    else -> if (cont.isActive) cont.resume(null)
                                }
                            }
                        }
                        wv.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean =
                                !allowed(request?.url?.toString().orEmpty())
                            override fun onPageFinished(v: WebView?, u: String?) { main.postDelayed({ poll(0) }, 300) }
                        }
                        wv.loadUrl(url)
                    }
                }
            }
        } finally {
            main.post { view?.let { runCatching { it.stopLoading(); it.destroy() } } }
        }
    }
}
