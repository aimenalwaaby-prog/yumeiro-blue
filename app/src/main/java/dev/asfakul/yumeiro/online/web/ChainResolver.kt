/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.content.Context
import dev.asfakul.yumeiro.stream.LinkHosts
import dev.asfakul.yumeiro.stream.MediaKind
import dev.asfakul.yumeiro.stream.StreamSniffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * ADCHAIN-2 (owner list 23, ADR-062): the two switches of Yumeiro's page browser, kept apart because
 * they do different things:
 *  - [filterAds]: the ad and pop-up filter (ad hosts never load, pop-ups and pop-unders are held back,
 *    click-catcher layers are switched off, generic ad boxes are hidden);
 *  - [resolveLinks]: the link-shortener walker (ADCHAIN-1) that waits out the site's timers, taps its
 *    Continue / Get Link buttons and opens the real link (media goes to Yumeiro's player).
 * Turning either off never clears cookies or the page's sign-in: it only stops Yumeiro acting on pages.
 * The page browser also has a Filter button for the current page only (a session switch, not saved).
 */
object BrowserFilters {
    private const val PREFS = "yu_browser_filters"
    private val _filterAds = MutableStateFlow(true)
    private val _resolveLinks = MutableStateFlow(true)
    private val _stopRedirects = MutableStateFlow(true)
    val filterAds: StateFlow<Boolean> = _filterAds
    val resolveLinks: StateFlow<Boolean> = _resolveLinks
    /** B12: a page moving to another site by itself (no tap) is stopped; the bar offers to open it. */
    val stopRedirects: StateFlow<Boolean> = _stopRedirects
    @Volatile private var loaded = false

    /** Reads the saved switches. Call off the main thread (Bridges.start); safe to call again. */
    fun start(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _filterAds.value = p.getBoolean("filter_ads", true)
        _resolveLinks.value = p.getBoolean("resolve_links", true)
        _stopRedirects.value = p.getBoolean("stop_redirects", true)
        WebSafety.start(context) // r37 item 30: pop-up switch, exceptions, manual lists and the user agent
        loaded = true
    }

    fun setFilterAds(context: Context, on: Boolean) {
        _filterAds.value = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("filter_ads", on).apply()
    }

    fun setResolveLinks(context: Context, on: Boolean) {
        _resolveLinks.value = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("resolve_links", on).apply()
    }

    fun setStopRedirects(context: Context, on: Boolean) {
        _stopRedirects.value = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("stop_redirects", on).apply()
    }

    val isLoaded: Boolean get() = loaded

    // The page browser's own Filter button: a choice for one page (web view), never saved.
    private val pages = java.util.Collections.synchronizedMap(java.util.WeakHashMap<android.webkit.WebView, Boolean>())
    private val shields = java.util.Collections.synchronizedMap(java.util.WeakHashMap<android.webkit.WebView, androidx.webkit.ScriptHandler>())

    /** Is the filter on for [view]: its own page choice, else the saved switch. Any thread. */
    fun pageOn(view: android.webkit.WebView?): Boolean = view?.let { pages[it] } ?: _filterAds.value

    /** The page's own choice, or null when it follows the saved switch. */
    fun pageChoice(view: android.webkit.WebView?): Boolean? = view?.let { pages[it] }

    /**
     * Turns the filter on or off for [view] only, and adds / removes the pop-up shield script that runs
     * before the page's own scripts. Cookies, storage and sign-ins are left as they are. Main thread.
     */
    fun setPage(view: android.webkit.WebView, on: Boolean) {
        pages[view] = on
        if (on) { if (shields[view] == null) add(view)?.let { shields[view] = it } }
        else shields.remove(view)?.let { h -> runCatching { h.remove() } }
    }

    /** R28 item 45: web views of the Websites browser, which get [BrowseShield]'s tap shield instead of the plain one. */
    private val browse = java.util.Collections.synchronizedMap(java.util.WeakHashMap<android.webkit.WebView, Boolean>())

    private fun add(view: android.webkit.WebView): androidx.webkit.ScriptHandler? =
        if (browse[view] == true) SafeWebView.addDocumentStart(view, BrowseShield.script(BrowseShield.strictSites(view.context)))
        else SafeWebView.addAdShield(view)

    /**
     * Adds the shield to a new web view when the filter is on for it. [browser]: the Websites browser (R28 item 45:
     * the page's own new-tab links and windows work, ad windows and tap hijacks don't). Main thread.
     */
    fun shield(view: android.webkit.WebView, browser: Boolean = false) {
        if (browser) browse[view] = true
        if (pageOn(view) && shields[view] == null) add(view)?.let { shields[view] = it }
    }

    /** The site's shield level changed: the script is put on again (it takes effect on the next load). Main thread. */
    fun reshield(view: android.webkit.WebView) {
        shields.remove(view)?.let { h -> runCatching { h.remove() } }
        if (pageOn(view)) add(view)?.let { shields[view] = it }
    }
}

/** ADCHAIN-2: what the end of a link chain is, so media opens in Yumeiro and pages stay pages. Pure. */
object ChainDestination {
    sealed interface Kind {
        /** A video or audio file / playlist: Yumeiro's player plays [url]. */
        data class Media(val url: String, val label: String) : Kind
        /** A file host whose share page maps to its documented file address (Pixeldrain, Drive, Dropbox, OneDrive). */
        data class FileHost(val url: String, val label: String) : Kind
        /** A file host that only gives the file to its own web page (Gofile): the page's player is started and its stream caught. */
        data class HostPage(val label: String) : Kind
        /** Any other page: it stays open in the browser. */
        data object Page : Kind
    }

    private val HOST_PAGES = listOf("gofile.io" to "Gofile", "mediafire.com" to "MediaFire", "krakenfiles.com" to "KrakenFiles")

    fun of(url: String?): Kind {
        val u = url?.trim().orEmpty()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) return Kind.Page
        StreamSniffer.fromUrl(u)?.let { s ->
            if (s.kind == MediaKind.HLS || s.kind == MediaKind.DASH || s.kind == MediaKind.VIDEO || s.kind == MediaKind.AUDIO) {
                return Kind.Media(u, s.kind.label)
            }
        }
        when (val r = runCatching { LinkHosts.classify(u) }.getOrNull()) {
            is LinkHosts.Direct -> return Kind.FileHost(r.url, r.host)
            else -> Unit
        }
        val host = hostOf(u) ?: return Kind.Page
        HOST_PAGES.firstOrNull { (h, _) -> host == h || host.endsWith(".$h") }?.let { return Kind.HostPage(it.second) }
        return Kind.Page
    }

    /** Lower-case host of [url] without "www.", or null. No regex (hot path). */
    fun hostOf(url: String?): String? {
        val rest = url?.substringAfter("://", "")?.takeIf { it.isNotEmpty() } ?: return null
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@').substringBefore(':').lowercase()
        return host.removePrefix("www.").takeIf { it.isNotEmpty() }
    }

    /** Same site: equal hosts, or one is a sub-domain of the other's registrable part (last two labels). */
    fun sameSite(a: String?, b: String?): Boolean {
        val ha = hostOf(a) ?: return false
        val hb = hostOf(b) ?: return false
        if (ha == hb) return true
        fun base(h: String) = h.split('.').takeLast(2).joinToString(".")
        return base(ha) == base(hb)
    }
}

/**
 * ADCHAIN-2: what happens to a new window (target=_blank, window.open) and to a top-level jump the page
 * makes by itself. Pure, unit tested. Ad hosts are recognised by [AdFilter]'s list, never by a guess.
 */
object PopupPolicy {
    /**
     * OPEN_HERE: load the address in this page; NEW_TAB: open it in a new website tab (GROUP E2: the person tapped a
     * link to another site); CAPTURE: let a hidden helper learn the address first (filter off, script-made window).
     */
    enum class Decision { OPEN_HERE, NEW_TAB, CAPTURE, BLOCK }

    /**
     * A page asked for a new window to [target] (null when Android can't tell where it goes).
     * [gesture] = the person tapped; [link] = the tap was on a real link (not a script-made window).
     */
    fun window(current: String?, target: String?, gesture: Boolean, link: Boolean, filter: Boolean, chainActive: Boolean, tabs: Boolean = false): Decision {
        val t = target?.trim().orEmpty()
        val web = t.startsWith("http://", true) || t.startsWith("https://", true)
        val elsewhere = web && !ChainDestination.sameSite(current, t)
        // Filter off: a normal browser opens what the person asked for (no tap, no window).
        if (!filter) return if (!gesture) Decision.BLOCK else if (web) (if (tabs && link && elsewhere) Decision.NEW_TAB else Decision.OPEN_HERE) else if (t.isEmpty()) Decision.CAPTURE else Decision.BLOCK
        if (!web || AdFilter.isAd(t)) return Decision.BLOCK
        if (!elsewhere) return Decision.OPEN_HERE
        // On a shortener page every tap opens an ad window: only the walker's own page changes count.
        if (chainActive) return Decision.BLOCK
        return if (gesture && link) (if (tabs) Decision.NEW_TAB else Decision.OPEN_HERE) else Decision.BLOCK
    }

    /** B12: what a main-frame navigation the page (or the person) started turns into. */
    sealed interface Nav {
        /** Let the web view load it. */
        data object Allow : Nav
        /** An app link with nothing to open here (market:, tel:, an intent without a web fallback): stopped, never handed to another app. */
        data object Block : Nav
        /** A video / audio file or playlist: Yumeiro's player plays it. */
        data class Play(val url: String, val label: String) : Nav
        /** Load [url] in this page instead (an intent: link's web fallback). */
        data class InApp(val url: String) : Nav
        /** Stop redirects: the page tried to move to another site by itself; the person can still open [url]. */
        data class Hold(val url: String) : Nav
    }

    /**
     * B12: a main-frame navigation from [current] to [target]. [gesture] = the person tapped; [serverRedirect] = an
     * HTTP redirect of a load already under way (sites that moved domain, http → https); [stop] = Settings → Stop
     * redirects; [chainActive] = the short-link walker is driving the page (its own jumps always go). Pure.
     */
    fun navigation(current: String?, target: String?, gesture: Boolean, serverRedirect: Boolean, stop: Boolean, chainActive: Boolean, allowed: (String) -> Boolean = { false }): Nav {
        val t = target?.trim().orEmpty()
        val scheme = t.substringBefore(':', "").lowercase()
        // r37 item 30: [allowed] = the person's allowed redirect links (a host, or one word inside the host).
        val held = { u: String -> stop && !chainActive && !gesture && !serverRedirect && !ChainDestination.sameSite(current, u) && !allowed(u) }
        if (scheme == "intent") {
            val fallback = intentFallback(t) ?: return Nav.Block
            return if (held(fallback)) Nav.Hold(fallback) else Nav.InApp(fallback)
        }
        if (scheme != "http" && scheme != "https") return Nav.Block
        (ChainDestination.of(t) as? ChainDestination.Kind.Media)?.let { return Nav.Play(it.url, it.label) }
        return if (held(t)) Nav.Hold(t) else Nav.Allow
    }

    /**
     * The web address an Android `intent:` link falls back to: its `S.browser_fallback_url`, else the same address
     * with its http(s) scheme (`intent://host/path#Intent;scheme=https;…`). Null when it only names an app. Pure.
     */
    fun intentFallback(url: String): String? {
        val frag = url.substringAfter("#Intent;", "")
        if (frag.isEmpty()) return null
        val extras = frag.split(';')
        extras.firstOrNull { it.startsWith("S.browser_fallback_url=") }?.let { raw ->
            val u = runCatching { java.net.URLDecoder.decode(raw.substringAfter('='), "UTF-8") }.getOrNull()
            if (u != null && (u.startsWith("http://", true) || u.startsWith("https://", true))) return u
        }
        val scheme = extras.firstOrNull { it.startsWith("scheme=") }?.substringAfter('=')?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val rest = url.substringAfter("intent://", "").substringBefore("#Intent;")
        return if (rest.isEmpty()) null else "$scheme://$rest"
    }

    /** The page itself moves to [target] in the main frame: true = stop it (an ad redirect). */
    fun blockJump(current: String?, target: String?, filter: Boolean): Boolean {
        if (!filter || target.isNullOrBlank()) return false
        if (ChainDestination.sameSite(current, target)) return false
        return AdFilter.isAd(target)
    }
}
