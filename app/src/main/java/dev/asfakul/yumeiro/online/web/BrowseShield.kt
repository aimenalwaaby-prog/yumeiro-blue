/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.content.Context
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

// Precompiled once (RegexGuardTest). A pop-under loader served from a random CloudFront host with one short
// numeric parameter (cinefreak.net loads `//d3h4vtr7axmx3p.cloudfront.net/?rtvhd=1541992`). Real CloudFront
// assets have a path; these have none.
private val RX_POPUNDER_CLOUDFRONT = Regex("^https?://[a-z0-9]{10,16}\\.cloudfront\\.net/?\\?[a-z]{3,8}=\\d{3,}(&[^/]*)?$", RegexOption.IGNORE_CASE)

/**
 * R28 item 45: the Websites browser's tap shield (Brave-style "Standard" and "Strict" per site).
 *
 * What it fixes, seen on cinefreak.net: an ad script adds page-wide tap listeners, and every tap either opens a
 * pop-under or sends the whole page to an ad that sends it back (a loop). The old shield replaced `window.open`
 * with a function that does nothing, so the site's own "open in new tab" links died too, and a long press on a
 * link did nothing.
 *
 *  - Tap listeners that a script from another site puts on the page are run inside a guard: while one runs,
 *    `window.open` is refused (Strict drops page-wide ones altogether).
 *  - A tap on a link with target=_blank (or a link the page's scripts would swallow) opens Yumeiro's new tab.
 *  - `window.open` from the page goes to Yumeiro: it opens a new tab only right after a real tap, never from
 *    inside another site's tap listener, and never to an ad (built-in filter, filter lists, pop-under loaders).
 *  - The page moving to another site right after a tap that wasn't on a link to that site is held ([hijack]).
 *  - Long press on a link or image: Open in new tab / in background / Copy / Share / Download (the dialog).
 *
 * Messages come over a WebMessageListener, so only the main frame of the page is listened to (ad iframes can't
 * open tabs). The page logic is pure and unit-tested; the script is device-tested (GroupR28BrowserAdsDeviceTest).
 */
object BrowseShield {
    enum class Level { STANDARD, STRICT }

    /** A tap the page script reported: when, and the link under it (null = not on a link). */
    data class Tap(val at: Long, val href: String?)

    /** What the page asked for; the dialog acts on it on the main thread. */
    interface Host {
        fun openTab(url: String, background: Boolean)
        fun held(url: String)
        /** The page script stopped a tap hijack to [url] (the page stays). */
        fun hijackHeld(url: String) = held(url)
    }

    const val TAP_MS = 1_500L
    private const val PREFS = "yu_browse_shield"

    private val taps = java.util.Collections.synchronizedMap(java.util.WeakHashMap<WebView, Tap>())
    private val presses = java.util.Collections.synchronizedMap(java.util.WeakHashMap<WebView, String>())
    private val hosts = java.util.Collections.synchronizedMap(java.util.WeakHashMap<WebView, Host>())
    private val attached = java.util.Collections.synchronizedMap(java.util.WeakHashMap<WebView, Boolean>())

    // region per-site level

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun siteKey(url: String?): String? = AdShield.hostOf(url)?.let(AdShield::site)

    fun level(c: Context, url: String?): Level =
        siteKey(url)?.let { if (prefs(c).getBoolean("strict_$it", false)) Level.STRICT else null } ?: Level.STANDARD

    fun setLevel(c: Context, url: String?, level: Level) {
        val k = siteKey(url) ?: return
        prefs(c).edit().putBoolean("strict_$k", level == Level.STRICT).apply()
    }

    // endregion

    // region pure rules (unit-tested)

    /** A pop-under loader address (no path, one short numeric parameter, random CloudFront host). */
    fun popunderLoader(url: String): Boolean = RX_POPUNDER_CLOUDFRONT.matches(url.trim())

    /**
     * A sub-resource request from a page on [pageUrl]: blocked when it is a pop-under loader, or a host of another
     * site that a filter list ([listed]) blocks. The site's own hosts are never blocked by the lists.
     */
    fun blockRequest(pageUrl: String?, url: String, listed: (String) -> Boolean): Boolean {
        if (popunderLoader(url)) return true
        val host = AdShield.hostOf(url) ?: return false
        if (pageUrl != null && AdShield.sameSite(pageUrl, url)) return false
        return listed(host)
    }

    /**
     * The page's main frame moves from [current] to [target] by a script, right after [tap]: true = a tap hijack
     * (hold it). A move to the site of the tapped link, to the same site, or with no tap just before is not one.
     * Server redirects are left to [PopupPolicy].
     */
    fun hijack(current: String?, target: String, tap: Tap?, now: Long, serverRedirect: Boolean): Boolean {
        if (serverRedirect || tap == null || now - tap.at !in 0..TAP_MS) return false
        val t = target.trim()
        if (!t.startsWith("http://", true) && !t.startsWith("https://", true)) return false
        if (ChainDestination.sameSite(current, t)) return false
        val href = tap.href?.takeIf { it.startsWith("http", true) } ?: return true
        return !ChainDestination.sameSite(href, t)
    }

    /**
     * `window.open([target])` from the page: open it in a new tab? Only right after a real tap ([tap]), never from
     * inside another site's tap listener ([foreign]) and never to an ad ([ad]). Strict: only the site's own pages
     * or the tapped link. Pure.
     */
    fun allowWindow(current: String?, target: String, tap: Tap?, now: Long, foreign: Boolean, ad: Boolean, level: Level, popups: Boolean = false, rule: WebSafety.Popup? = null): Boolean {
        val t = target.trim()
        if (!t.startsWith("http://", true) && !t.startsWith("https://", true)) return false
        if (tap == null || now - tap.at !in 0..TAP_MS || foreign || ad) return false
        if (ChainDestination.sameSite(current, t)) return true
        if (tap.href != null && ChainDestination.sameSite(tap.href, t)) return true
        // r37 item 30: with the pop-up blocker on, another site's window opens only when the person always allows it.
        if (rule != null) return rule == WebSafety.Popup.ALLOW
        if (popups) return false
        return level == Level.STANDARD
    }

    // endregion

    // region web view

    fun lastTap(view: WebView?): Tap? = view?.let { taps[it] }
    /** The link under the last touch (for a long press on an image inside a link). */
    fun lastPress(view: WebView?): String? = view?.let { presses[it] }

    /** The dialog showing [view] now (kept pages come back in a new composition). Main thread. */
    fun bind(view: WebView, host: Host) { hosts[view] = host }

    /**
     * Listens to the page script of [view] (once per web view). [isAd] decides ad targets. Returns false when this
     * WebView has no WebMessageListener (very old WebView): the plain shield ([AdShield]) is used then.
     */
    fun attach(view: WebView, context: Context, pageUrl: () -> String?, isAd: (String) -> Boolean): Boolean {
        if (attached[view] == true) return true
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return false
        val ok = runCatching {
            WebViewCompat.addWebMessageListener(view, "YuShield", setOf("*")) { v, message, _, isMainFrame, _ ->
                if (!isMainFrame) return@addWebMessageListener // ad frames can't open tabs
                val o = runCatching { JSONObject(message.data.orEmpty()) }.getOrNull() ?: return@addWebMessageListener
                val now = System.currentTimeMillis()
                val href = o.optString("u").takeIf { it.startsWith("http", true) }
                when (o.optString("t")) {
                    "tap" -> taps[v] = Tap(now, href)
                    // R28-45: the page script cancelled a hijack itself (Navigation API), so no tap/navigation race.
                    "hijack" -> if (href != null) {
                        android.util.Log.w("YuShield", "held a tap hijack to ${AdShield.hostOf(href)} (page)")
                        hosts[v]?.hijackHeld(href)
                    }
                    "press" -> if (href != null) presses[v] = href else presses.remove(v)
                    "blank" -> if (href != null) {
                        taps[v] = Tap(now, href)
                        if (!isAd(href)) hosts[v]?.openTab(href, false) else hosts[v]?.held(href)
                    }
                    "open" -> if (href != null) {
                        val page = pageUrl()
                        val lvl = level(context, page)
                        val rule = WebSafety.popupRule(href)
                        if (allowWindow(page, href, taps[v], now, o.optBoolean("f"), isAd(href), lvl, WebSafety.blockPopups.value, rule)) hosts[v]?.openTab(href, false)
                        else if (rule != WebSafety.Popup.BLOCK && !o.optBoolean("f") && !isAd(href) && lastTap(v)?.let { now - it.at <= TAP_MS } == true) hosts[v]?.held(href)
                        else android.util.Log.w("YuShield", "refused a window to ${AdShield.hostOf(href)}")
                    }
                }
            }
            true
        }.getOrDefault(false)
        if (ok) attached[view] = true
        return ok
    }

    /** Sites set to Strict (their last two labels, as the page script compares them). */
    fun strictSites(c: Context): List<String> =
        prefs(c).all.filter { (k, v) -> k.startsWith("strict_") && v == true }.keys.map { it.removePrefix("strict_") }.sorted()

    /** The document-start script; [strict] = the sites set to Strict. Pure. */
    fun script(strict: List<String>): String =
        JS.replace("__STRICT__", strict.filter { s -> s.all { it.isLetterOrDigit() || it == '.' || it == '-' } }.joinToString(",") { "'$it'" })

    // endregion

    /**
     * Runs before the page's own scripts, in every frame (frames only get the window guard; only the main frame
     * talks to Yumeiro). Kept small and defensive: any failure leaves the page as it was.
     */
    private const val JS = """(function(){try{
if(window.__yuShield)return;window.__yuShield=1;""" + AdGate.SINK_FN + """
var top=(window.top===window);var post=function(o){try{if(top&&window.YuShield)YuShield.postMessage(JSON.stringify(o));}catch(e){}};
var here=location.host;var site=function(h){h=(h||'').toLowerCase().split(':')[0];var p=h.split('.');return p.length>2?p.slice(-2).join('.'):h;};
var STRICT=[__STRICT__].indexOf(site(here))>=0;
var foreignNow=0;var TAPS={click:1,mousedown:1,mouseup:1,pointerdown:1,pointerup:1,touchstart:1,touchend:1,auxclick:1};
var fromOther=function(){try{var s=document.currentScript;var src=(s&&s.src)||'';if(!src){var st=(new Error()).stack||'';var m=st.match(/https?:\/\/[^\s)\/]+/g)||[];for(var i=0;i<m.length;i++){var h=m[i].replace(/^https?:\/\//,'');if(site(h)!==site(here))return true;}return false;}
var a=document.createElement('a');a.href=src;return site(a.host)!==site(here);}catch(e){return false;}};
var global=function(t){return t===window||t===document||t===document.documentElement||t===document.body;};
var wraps=new WeakMap();var add=EventTarget.prototype.addEventListener;var rem=EventTarget.prototype.removeEventListener;
EventTarget.prototype.addEventListener=function(type,fn,opt){try{if(fn&&TAPS[type]&&fromOther()){
if(STRICT&&global(this))return;
var w=wraps.get(fn);if(!w){w=function(e){foreignNow++;try{return typeof fn==='function'?fn.call(this,e):fn.handleEvent(e);}finally{var self=this;setTimeout(function(){foreignNow--;},0);}};wraps.set(fn,w);}
return add.call(this,type,w,opt);}}catch(e){}return add.call(this,type,fn,opt);};
EventTarget.prototype.removeEventListener=function(type,fn,opt){var w=fn&&wraps.get(fn);return rem.call(this,type,w||fn,opt);};
var open=function(u){try{if(u==null||u==='')return null;var a=document.createElement('a');a.href=String(u);post({t:'open',u:a.href,f:foreignNow>0});
if(top&&foreignNow===0&&Date.now()-tapAt<1500)return yuSink(a.href);}catch(e){}return null;};
try{Object.defineProperty(window,'open',{value:open,writable:false,configurable:false});}catch(e){window.open=open;}
var linkOf=function(e){var n=e.target;while(n&&n!==document){if(n.tagName==='A'&&n.href)return n;n=n.parentNode;}return null;};
add.call(window,'touchstart',function(e){var a=linkOf(e);post({t:'press',u:a?a.href:''});},{capture:true,passive:true});
var tapAt=0,tapHref='';
add.call(window,'click',function(e){if(!top)return;var a=linkOf(e);var href=a?a.href:'';tapAt=Date.now();tapHref=href;
if(a&&/^https?:/i.test(href)&&(a.target==='_blank'||a.target==='_new')&&!e.defaultPrevented&&e.button===0){e.preventDefault();e.stopImmediatePropagation();post({t:'blank',u:href});return;}
post({t:'tap',u:href});},true);
var hostOf=function(u){var a=document.createElement('a');a.href=u;return a.host;};
try{if(top&&window.navigation)add.call(window.navigation,'navigate',function(e){try{
if(e.userInitiated||e.navigationType==='reload'||e.navigationType==='traverse'||!e.cancelable)return;
var d=(e.destination&&e.destination.url)||'';if(!/^https?:/i.test(d))return;var ds=site(hostOf(d));if(ds===site(here))return;
if(!(foreignNow>0||Date.now()-tapAt<=1500))return;
if(!(foreignNow>0)&&/^https?:/i.test(tapHref)&&site(hostOf(tapHref))===ds)return;
e.preventDefault();post({t:'hijack',u:d});}catch(x){}});}catch(e){}
var kill=function(){try{var els=document.querySelectorAll('body > div, body > a, body > iframe');for(var i=0;i<els.length;i++){var el=els[i];var cs=getComputedStyle(el);
var z=parseInt(cs.zIndex||'0',10);var src=(el.src||el.href||'')+'';
if(src.indexOf('challenges.cloudflare.com')>=0||src.indexOf('hcaptcha')>=0||src.indexOf('recaptcha')>=0)continue;
if((cs.position==='fixed'||cs.position==='absolute')&&z>=2147483000&&el.offsetWidth>=window.innerWidth*0.9&&el.offsetHeight>=window.innerHeight*0.9&&!(el.innerText||'').trim()){el.remove();}}}catch(e){}};
add.call(document,'DOMContentLoaded',kill);setTimeout(kill,1500);setTimeout(kill,4000);
}catch(e){}})();"""
}
