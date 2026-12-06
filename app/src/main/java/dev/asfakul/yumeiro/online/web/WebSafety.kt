/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * r37 item 30: the person's own rules for the Websites browser (browser tab only; the player is never affected).
 *
 *  - Ad blocking → Manual blocklist (always block this domain) and Whitelist (never block it, e.g. a video host a
 *    list blocked by mistake).
 *  - WebView safety → the pop-up blocker (its own switch; the redirect blocker is [BrowserFilters.stopRedirects]),
 *    allowed redirect links (a full host, or one word that any host containing it matches: "filester" lets
 *    filester.com, filester.gg and filester.sh through), and pop-up exceptions (Always allow / Block always, from the
 *    pop-up prompt or added by hand; removing one undoes a mistaken tap).
 *  - The browser's user agent: Automatic (Chrome without the WebView markers), Android default, or custom.
 *
 * Everything is kept in memory after the first read, so the request filter never touches the disk.
 */
object WebSafety {
    private const val PREFS = "yu_web_safety"

    enum class Popup { ALLOW, BLOCK }
    enum class Agent { AUTO, ANDROID, CUSTOM }

    private val _blockPopups = MutableStateFlow(true)
    val blockPopups: StateFlow<Boolean> = _blockPopups
    private val _autoUpdate = MutableStateFlow(true)
    val autoUpdateLists: StateFlow<Boolean> = _autoUpdate
    private val _version = MutableStateFlow(0)
    /** Bumps on every change, for screens that list the rules. */
    val version: StateFlow<Int> = _version

    @Volatile private var loaded = false
    @Volatile private var manual: List<String> = emptyList()
    @Volatile private var white: List<String> = emptyList()
    @Volatile private var redirects: List<String> = emptyList()
    @Volatile private var popups: Map<String, Popup> = emptyMap()
    @Volatile private var agent: Agent = Agent.AUTO
    @Volatile private var customAgent: String = ""

    /** Verification pages are never blocked (Hikari 0.3.84 idea): a blocked challenge leaves the site unusable. */
    private val NEVER_BLOCK = listOf("challenges.cloudflare.com", "hcaptcha.com", "recaptcha.net")

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun start(c: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val p = prefs(c)
            _blockPopups.value = p.getBoolean("popups", true)
            _autoUpdate.value = p.getBoolean("auto_update", true)
            manual = strings(p.getString("manual", null))
            white = strings(p.getString("white", null))
            redirects = strings(p.getString("redirects", null))
            popups = runCatching {
                val o = JSONObject(p.getString("popup_ex", null) ?: "{}")
                o.keys().asSequence().mapNotNull { k -> runCatching { k to Popup.valueOf(o.getString(k)) }.getOrNull() }.toMap()
            }.getOrDefault(emptyMap())
            agent = runCatching { Agent.valueOf(p.getString("ua_mode", null) ?: "AUTO") }.getOrDefault(Agent.AUTO)
            customAgent = p.getString("ua_custom", null).orEmpty()
            loaded = true
        }
    }

    private fun strings(raw: String?): List<String> = runCatching {
        val a = JSONArray(raw ?: "[]"); (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun save(c: Context, key: String, list: List<String>) {
        prefs(c).edit().putString(key, JSONArray(list).toString()).apply()
        _version.value++
    }

    // region pure rules (unit-tested)

    /** A host typed or pasted by the person ("https://Ads.Example.com/x", "*.example.com", "example.com") → "ads.example.com". */
    fun normHost(input: String): String? {
        var s = input.trim().lowercase()
        if (s.isEmpty()) return null
        s = s.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        if (s.startsWith('[')) return null
        s = s.substringBefore(':').removePrefix("*.").removePrefix(".").trimEnd('.')
        if (s.isEmpty() || s.length > 253 || !s.contains('.')) return null
        if (!s.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' }) return null
        return s
    }

    /** An allowed-redirect entry: a full host, or one word (letters, digits, dashes) that any host containing it matches. */
    fun normRedirect(input: String): String? {
        val t = input.trim().lowercase()
        if (t.isEmpty()) return null
        if (!t.contains('.') && !t.contains('/')) return t.takeIf { w -> w.length >= 3 && w.all { it.isLetterOrDigit() || it == '-' } }
        return normHost(t)
    }

    /** [host] is [entry] or one of its subdomains. */
    fun underHost(host: String, entry: String): Boolean = host == entry || host.endsWith(".$entry")

    fun inList(list: List<String>, host: String?): Boolean {
        val h = host?.lowercase()?.trimEnd('.') ?: return false
        return list.any { underHost(h, it) }
    }

    /** [url] is let through by the allowed-redirect [entries] (host entries match subdomains; word entries match inside the host). */
    fun redirectAllowedBy(entries: List<String>, url: String?): Boolean {
        val h = ChainDestination.hostOf(url) ?: return false
        return entries.any { e -> if (e.contains('.')) underHost(h, e) else h.contains(e) }
    }

    /** The person's choice for pop-ups to [url]'s host (or a parent domain of it); null = ask. */
    fun popupRuleIn(map: Map<String, Popup>, url: String?): Popup? {
        var h = ChainDestination.hostOf(url) ?: return null
        while (true) {
            map[h]?.let { return it }
            val dot = h.indexOf('.')
            if (dot < 0 || dot == h.lastIndexOf('.')) return null
            h = h.substring(dot + 1)
        }
    }

    /** The user agent the browser presents: [android] = the WebView's own. */
    fun agentFor(mode: Agent, custom: String, android: String?): String? = when (mode) {
        Agent.AUTO -> BrowserUa.plain(android)
        Agent.ANDROID -> android
        Agent.CUSTOM -> custom.trim().takeIf { it.isNotEmpty() } ?: BrowserUa.plain(android)
    }

    // endregion

    // region state (in memory after start)

    fun neverBlock(host: String?): Boolean = inList(NEVER_BLOCK, host)
    fun whitelisted(host: String?): Boolean = inList(white, host)
    fun manuallyBlocked(host: String?): Boolean = inList(manual, host)
    fun redirectAllowed(url: String?): Boolean = redirectAllowedBy(redirects, url)
    fun popupRule(url: String?): Popup? = popupRuleIn(popups, url)

    fun manualList(): List<String> = manual
    fun whitelist(): List<String> = white
    fun allowedRedirects(): List<String> = redirects
    fun popupExceptions(): List<Pair<String, Popup>> = popups.entries.map { it.key to it.value }.sortedBy { it.first }
    fun agentMode(): Agent = agent
    fun customAgent(): String = customAgent
    fun userAgent(android: String?): String? = agentFor(agent, customAgent, android)

    fun setBlockPopups(c: Context, on: Boolean) { start(c); prefs(c).edit().putBoolean("popups", on).apply(); _blockPopups.value = on }
    fun setAutoUpdate(c: Context, on: Boolean) { start(c); prefs(c).edit().putBoolean("auto_update", on).apply(); _autoUpdate.value = on }

    /** Adds [input] to the manual blocklist; returns the stored host or null when it isn't a host. Removes it from the whitelist. */
    fun addManual(c: Context, input: String): String? {
        start(c)
        val h = normHost(input) ?: return null
        if (h !in manual) { manual = (manual + h).sorted(); save(c, "manual", manual) }
        if (h in white) { white = white - h; save(c, "white", white) }
        return h
    }
    fun removeManual(c: Context, host: String) { start(c); manual = manual - host; save(c, "manual", manual) }

    fun addWhite(c: Context, input: String): String? {
        start(c)
        val h = normHost(input) ?: return null
        if (h !in white) { white = (white + h).sorted(); save(c, "white", white) }
        if (h in manual) { manual = manual - h; save(c, "manual", manual) }
        return h
    }
    fun removeWhite(c: Context, host: String) { start(c); white = white - host; save(c, "white", white) }

    fun addRedirect(c: Context, input: String): String? {
        start(c)
        val e = normRedirect(input) ?: return null
        if (e !in redirects) { redirects = (redirects + e).sorted(); save(c, "redirects", redirects) }
        return e
    }
    fun removeRedirect(c: Context, entry: String) { start(c); redirects = redirects - entry; save(c, "redirects", redirects) }

    /** Always allow / Block always pop-ups to [input]'s host. */
    fun setPopup(c: Context, input: String, rule: Popup): String? {
        start(c)
        val h = normHost(input) ?: return null
        popups = popups + (h to rule)
        savePopups(c)
        return h
    }
    fun removePopup(c: Context, host: String) { start(c); popups = popups - host; savePopups(c) }
    private fun savePopups(c: Context) {
        val o = JSONObject(); popups.forEach { (k, v) -> o.put(k, v.name) }
        prefs(c).edit().putString("popup_ex", o.toString()).apply()
        _version.value++
    }

    fun setAgent(c: Context, mode: Agent, custom: String = customAgent) {
        start(c)
        agent = mode; customAgent = custom.trim()
        prefs(c).edit().putString("ua_mode", mode.name).putString("ua_custom", customAgent).apply()
        _version.value++
    }

    // endregion
}
