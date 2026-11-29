/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.addons

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * R28 item 45: community ad and tracker filter lists for the built-in browser (Websites, stream finder), the way
 * Brave and uBlock Origin use them. The lists are downloaded at run time from their publishers (never shipped in
 * the APK), cached on the phone, refreshed every [REFRESH_MS] and managed in Settings → Add-ons & libraries.
 *
 * Only the network part of the syntax is used, which is what a WebView can enforce:
 *  - `||host^` (optionally with `$third-party`, `$script`, `$popup`, `$subdocument`, `$image`, `$xmlhttprequest`,
 *    `$all`, `$document`) blocks that host and its subdomains;
 *  - `@@||host^` is an exception (never blocked);
 *  - rules limited to some sites (`$domain=`), first-party only (`$~third-party`), path rules and regex rules are
 *    skipped (the built-in patterns cover the video-ad paths);
 *  - `example.com##.selector` (cosmetic rules for one site) hide those elements on that site.
 * Licences: EasyList and EasyPrivacy are GPLv3 / CC BY-SA 3.0, uBlock filters GPLv3; they are fetched, not copied.
 */
object AdFilterLists {
    private const val TAG = "YuAdLists"
    const val REFRESH_MS = 4L * 24 * 60 * 60 * 1000
    private const val MAX_BYTES = 8L * 1024 * 1024
    private const val PREFS = "yu_adlists"

    data class FilterList(val id: String, val name: String, val url: String, val licence: String, val onByDefault: Boolean)

    val LISTS = listOf(
        FilterList("easylist", "EasyList", "https://easylist.to/easylist/easylist.txt", "GPLv3 / CC BY-SA 3.0", true),
        FilterList("easyprivacy", "EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt", "GPLv3 / CC BY-SA 3.0", true),
        FilterList("ubo", "uBlock filters", "https://ublockorigin.github.io/uAssets/filters/filters.txt", "GPLv3", true),
    )

    /** Parsed rules of one list. */
    class Rules(val block: Set<String>, val allow: Set<String>, val cosmetic: Map<String, List<String>>) {
        val size: Int get() = block.size + allow.size + cosmetic.values.sumOf { it.size }
    }

    @Volatile private var merged: Rules = Rules(emptySet(), emptySet(), emptyMap())
    @Volatile private var loadedFor: Set<String>? = null

    private val SKIP_OPTIONS = setOf("domain", "~third-party", "first-party", "1p", "important", "redirect", "redirect-rule", "removeparam", "csp", "header", "permissions", "replace", "urltransform", "badfilter", "denyallow", "to", "from")
    private val TYPE_OPTIONS = setOf("third-party", "3p", "script", "popup", "subdocument", "frame", "image", "xmlhttprequest", "xhr", "all", "document", "doc", "media", "object", "ping", "other", "websocket", "stylesheet", "css", "font")

    /** Pure: one list's text → its rules. Unit-tested. */
    fun parse(text: String): Rules {
        val block = HashSet<String>(); val allow = HashSet<String>(); val cosmetic = HashMap<String, MutableList<String>>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line[0] == '!' || line[0] == '[') continue
            val hide = line.indexOf("##")
            if (hide > 0 && !line.contains("#@#") && !line.contains("#?#") && !line.contains("#$#")) {
                val sel = line.substring(hide + 2).trim()
                // Procedural / scriptlet rules (`:has-text`, `+js(`) aren't CSS the WebView can use.
                if (sel.isEmpty() || sel.startsWith("+js") || sel.contains(":has-text") || sel.contains(":-abp") || sel.contains(":matches-") || sel.contains(":upward") || sel.contains(":xpath") || sel.contains(":remove") || sel.contains(":style")) continue
                for (d in line.substring(0, hide).split(',')) {
                    val dom = d.trim().lowercase()
                    if (dom.isEmpty() || dom.startsWith("~") || dom.contains('*') || dom.contains('/')) continue
                    cosmetic.getOrPut(dom) { ArrayList() }.add(sel)
                }
                continue
            }
            if (line.contains('#')) continue
            val exception = line.startsWith("@@")
            val body = if (exception) line.substring(2) else line
            if (!body.startsWith("||")) continue
            val dollar = body.indexOf('$')
            val pattern = if (dollar >= 0) body.substring(0, dollar) else body
            val options = if (dollar >= 0) body.substring(dollar + 1).split(',').map { it.trim().lowercase() } else emptyList()
            if (options.any { o -> o.substringBefore('=') in SKIP_OPTIONS || (o.substringBefore('=') !in TYPE_OPTIONS && !o.startsWith("~")) }) continue
            if (!pattern.endsWith("^") && !pattern.endsWith("^|")) continue
            val host = pattern.removePrefix("||").removeSuffix("|").removeSuffix("^").lowercase()
            if (host.isEmpty() || !host.contains('.') || host.any { it == '/' || it == '*' || it == '^' || it == '?' || it == '=' || it == ':' }) continue
            if (exception) allow += host else block += host
        }
        return Rules(block, allow, cosmetic)
    }

    /** Pure: [host] (or a parent domain) is blocked by [rules] and not excepted. Unit-tested. */
    fun blocks(rules: Rules, host: String): Boolean {
        var h = host.lowercase().trimEnd('.')
        var blocked = false
        while (true) {
            if (h in rules.allow) return false
            if (!blocked && h in rules.block) blocked = true
            val dot = h.indexOf('.')
            if (dot < 0 || dot == h.lastIndexOf('.')) return blocked
            h = h.substring(dot + 1)
        }
    }

    /** Pure: the cosmetic selectors for [pageHost] and its parent domains. */
    fun selectorsFor(rules: Rules, pageHost: String): List<String> {
        val out = ArrayList<String>()
        var h = pageHost.lowercase().trimEnd('.')
        while (true) {
            rules.cosmetic[h]?.let(out::addAll)
            val dot = h.indexOf('.')
            if (dot < 0) break
            h = h.substring(dot + 1)
        }
        return out.distinct().take(400)
    }

    // region state on the phone

    private fun dir(c: Context) = File(c.filesDir, "adfilters").apply { mkdirs() }
    private fun file(c: Context, id: String) = File(dir(c), "$id.txt")
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(c: Context, id: String): Boolean = prefs(c).getBoolean("on_$id", LISTS.firstOrNull { it.id == id }?.onByDefault ?: false)
    fun setEnabled(c: Context, id: String, on: Boolean) { prefs(c).edit().putBoolean("on_$id", on).apply(); loadedFor = null }

    /** The merged rules of the enabled, downloaded lists (loaded once, again after a change). */
    fun rules(c: Context): Rules {
        val want = LISTS.filter { enabled(c, it.id) && file(c, it.id).isFile }.map { it.id }.toSet()
        if (loadedFor == want) return merged
        synchronized(this) {
            if (loadedFor == want) return merged
            val parts = want.mapNotNull { id -> runCatching { parse(file(c, id).readText()) }.onFailure { Log.w(TAG, "$id: ${it.message}") }.getOrNull() }
            val cos = HashMap<String, MutableList<String>>()
            parts.forEach { r -> r.cosmetic.forEach { (k, v) -> cos.getOrPut(k) { ArrayList() }.addAll(v) } }
            merged = Rules(parts.flatMapTo(HashSet()) { it.block }, parts.flatMapTo(HashSet()) { it.allow }, cos)
            loadedFor = want
            if (dev.asfakul.yumeiro.BuildConfig.DEBUG) Log.i(TAG, "rules loaded lists=$want block=${merged.block.size} allow=${merged.allow.size} cosmetic=${merged.cosmetic.size}")
            return merged
        }
    }

    /** Quick check from the browser's request filter. Safe before anything is downloaded (returns false). */
    fun isBlocked(c: Context, host: String): Boolean = runCatching { blocks(rules(c), host) }.getOrDefault(false)

    fun lastFetched(c: Context, id: String): Long = file(c, id).takeIf { it.isFile }?.lastModified() ?: 0L

    /** Downloads [id] again when it is older than [REFRESH_MS] (or [force]). */
    suspend fun refresh(c: Context, id: String, force: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val list = LISTS.firstOrNull { it.id == id } ?: error("Unknown list")
            val f = file(c, id)
            if (!force && f.isFile && System.currentTimeMillis() - f.lastModified() < REFRESH_MS) return@runCatching parse(f.readText()).size
            val text = NetworkClient.get(c).newCall(Request.Builder().url(list.url).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val len = r.body.contentLength()
                require(len <= MAX_BYTES) { "The list is too big" }
                val src = r.body.source(); src.request(MAX_BYTES + 1)
                require(src.buffer.size <= MAX_BYTES) { "The list is too big" }
                src.buffer.readUtf8()
            }
            val n = parse(text).size
            require(n > 100) { "The download isn't a filter list" }
            val tmp = File(f.parentFile, f.name + ".part"); tmp.writeText(text)
            require(tmp.renameTo(f)) { "Couldn't save the list" }
            loadedFor = null
            n
        }
    }

    /** Refreshes every enabled list that is due. Called with the add-on auto-updates. */
    suspend fun refreshDue(c: Context): List<String> = LISTS.filter { enabled(c, it.id) }.mapNotNull { l ->
        val before = lastFetched(c, l.id)
        refresh(c, l.id).getOrNull()?.takeIf { lastFetched(c, l.id) != before }?.let { l.name }
    }

    fun delete(c: Context, id: String) { file(c, id).delete(); loadedFor = null }

    /** The lists as rows of the add-on page. */
    fun items(c: Context): List<AddonManager.Item> = LISTS.map { l ->
        val f = file(c, l.id)
        val at = lastFetched(c, l.id)
        AddonManager.Item(
            AddonManager.Kind.FILTER, l.id, l.name,
            if (at > 0) java.text.DateFormat.getDateInstance().format(java.util.Date(at)) else "",
            l.licence, if (f.isFile) f.length() else 0, auto = enabled(c, l.id), canDelete = f.isFile, canRefresh = true,
        )
    }

    // endregion
}
