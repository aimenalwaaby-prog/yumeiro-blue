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
import dev.asfakul.yumeiro.online.web.HostSet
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
 * r37 item 30: host lists too (StevenBlack, yoyo.org, AdAway, hagezi-style `domain` / `*.domain` lines: every name
 * on a `0.0.0.0 host` / `127.0.0.1 host` / plain line is blocked), the language lists of the EasyList and AdGuard
 * families, lists the person adds by URL (or picks from the most-starred GitHub repos, [BlocklistDiscovery]),
 * manual / automatic updates and the active rule count. The merged hosts are kept as 64-bit hashes ([HostSet]) and
 * each list gets a small index file next to its text, so opening a page never parses megabytes of text.
 * Licences: the lists are fetched from their publishers at run time, never copied into the app.
 */
object AdFilterLists {
    private const val TAG = "YuAdLists"
    const val REFRESH_MS = 4L * 24 * 60 * 60 * 1000
    private const val MAX_BYTES = 8L * 1024 * 1024
    private const val PREFS = "yu_adlists"
    private const val INDEX_MAGIC = 0x59554931

    /** [language] = a list for sites in one language (off until the person turns it on). */
    data class FilterList(val id: String, val name: String, val url: String, val licence: String, val onByDefault: Boolean, val language: String? = null, val custom: Boolean = false)

    val LISTS = listOf(
        FilterList("easylist", "EasyList", "https://easylist.to/easylist/easylist.txt", "GPLv3 / CC BY-SA 3.0", true),
        FilterList("easyprivacy", "EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt", "GPLv3 / CC BY-SA 3.0", true),
        FilterList("ubo", "uBlock filters", "https://ublockorigin.github.io/uAssets/filters/filters.txt", "GPLv3", true),
        FilterList("stevenblack", "StevenBlack hosts", "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "MIT", true),
        FilterList("yoyo", "Peter Lowe's list (yoyo.org)", "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext", "pgl.yoyo.org terms", true),
        FilterList("adaway", "AdAway hosts", "https://adaway.org/hosts.txt", "CC BY 3.0", true),
        FilterList("adguard_base", "AdGuard Base", "https://filters.adtidy.org/android/filters/2_optimized.txt", "GPLv3", false),
        FilterList("adguard_mobile", "AdGuard Mobile Ads", "https://filters.adtidy.org/android/filters/11_optimized.txt", "GPLv3", false),
        FilterList("indian", "IndianList", "https://easylist-downloads.adblockplus.org/indianlist.txt", "GPLv3 / CC BY-SA 3.0", false, "Bengali, Hindi and other Indian languages"),
        FilterList("china", "EasyList China", "https://easylist-downloads.adblockplus.org/easylistchina.txt", "GPLv3 / CC BY-SA 3.0", false, "Chinese"),
        FilterList("germany", "EasyList Germany", "https://easylist.to/easylistgermany/easylistgermany.txt", "GPLv3 / CC BY-SA 3.0", false, "German"),
        FilterList("france", "Liste FR", "https://easylist-downloads.adblockplus.org/liste_fr.txt", "GPLv3 / CC BY-SA 3.0", false, "French"),
        FilterList("italy", "EasyList Italy", "https://easylist-downloads.adblockplus.org/easylistitaly.txt", "GPLv3 / CC BY-SA 3.0", false, "Italian"),
        FilterList("spanish", "EasyList Spanish", "https://easylist-downloads.adblockplus.org/easylistspanish.txt", "GPLv3 / CC BY-SA 3.0", false, "Spanish"),
        FilterList("portuguese", "EasyList Portuguese", "https://easylist-downloads.adblockplus.org/easylistportuguese.txt", "GPLv3 / CC BY-SA 3.0", false, "Portuguese"),
        FilterList("russian", "RU AdList", "https://easylist-downloads.adblockplus.org/advblock.txt", "CC BY-SA 3.0", false, "Russian and Ukrainian"),
        FilterList("arabic", "Liste AR", "https://easylist-downloads.adblockplus.org/Liste_AR.txt", "GPLv3 / CC BY-SA 3.0", false, "Arabic"),
        FilterList("indonesian", "ABPindo", "https://raw.githubusercontent.com/ABPindo/indonesianadblockrules/master/subscriptions/abpindo.txt", "GPLv3", false, "Indonesian and Malay"),
        FilterList("vietnamese", "ABPVN", "https://raw.githubusercontent.com/abpvn/abpvn/master/filter/abpvn.txt", "GPLv3", false, "Vietnamese"),
        FilterList("japanese", "AdGuard Japanese", "https://filters.adtidy.org/android/filters/7_optimized.txt", "GPLv3", false, "Japanese"),
        FilterList("turkish", "AdGuard Turkish", "https://filters.adtidy.org/android/filters/13_optimized.txt", "GPLv3", false, "Turkish"),
        FilterList("russian_ag", "AdGuard Russian", "https://filters.adtidy.org/android/filters/1_optimized.txt", "GPLv3", false, "Russian"),
        FilterList("korean", "KoreanList", "https://easylist-downloads.adblockplus.org/koreanlist.txt", "GPLv3 / CC BY-SA 3.0", false, "Korean"),
    )

    /** Parsed rules of one list. */
    class Rules(val block: Set<String>, val allow: Set<String>, val cosmetic: Map<String, List<String>>) {
        val size: Int get() = block.size + allow.size + cosmetic.values.sumOf { it.size }
    }

    /** The merged rules of every enabled list, hosts as hashes. [count] = the active rule count shown in Settings. */
    class Active(val block: HostSet, val allow: HostSet, val cosmetic: Map<String, List<String>>) {
        val count: Int = block.size + allow.size + cosmetic.values.sumOf { it.size }
    }

    @Volatile private var merged: Active = Active(HostSet(), HostSet(), emptyMap())
    @Volatile private var loadedFor: Set<String>? = null

    private val SKIP_OPTIONS = setOf("domain", "~third-party", "first-party", "1p", "important", "redirect", "redirect-rule", "removeparam", "csp", "header", "permissions", "replace", "urltransform", "badfilter", "denyallow", "to", "from")
    private val TYPE_OPTIONS = setOf("third-party", "3p", "script", "popup", "subdocument", "frame", "image", "xmlhttprequest", "xhr", "all", "document", "doc", "media", "object", "ping", "other", "websocket", "stylesheet", "css", "font")
    private val HOSTS_SKIP = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "ip6-localhost", "ip6-loopback", "ip6-localnet", "ip6-mcastprefix", "ip6-allnodes", "ip6-allrouters", "ip6-allhosts", "0.0.0.0")

    /** A plain host name of a host list (`ads.example.com`), not an IP and not adblock syntax. */
    internal fun hostName(t: String): Boolean {
        if (t.length < 4 || t.length > 253 || t[0] == '.' || t[0] == '-' || t.last() == '.' || t.last() == '-') return false
        if (!t.contains('.') || t in HOSTS_SKIP) return false
        if (!t.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' || it == '_' }) return false
        if (t.contains("..")) return false
        val tld = t.substringAfterLast('.')
        return tld.isNotEmpty() && tld.any { it in 'a'..'z' } && tld !in FILE_ENDINGS
    }

    /** Adblock lists have bare file names ("adframe.js"); they are not hosts. */
    private val FILE_ENDINGS = setOf("js", "gif", "png", "jpg", "jpeg", "php", "html", "htm", "swf", "css", "aspx", "asp", "cgi", "jsp", "json", "xml", "txt", "svg", "webp", "mp4", "ico")


    private fun ipToken(t: String): Boolean = t.contains(':') || (t.isNotEmpty() && t.all { it.isDigit() || it == '.' })

    /** Pure: one list's text → its rules (adblock syntax, hosts files and plain domain lists). Unit-tested. */
    fun parse(text: String): Rules {
        val block = HashSet<String>(); val allow = HashSet<String>(); val cosmetic = HashMap<String, MutableList<String>>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line[0] == '!' || line[0] == '[' || line[0] == '#') continue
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
            // r37 item 30: hosts files (`0.0.0.0 ads.example.com # note`) and plain / wildcard domain lists.
            if (!line.startsWith("||") && !line.startsWith("@@")) {
                val bare = line.substringBefore(" #").substringBefore("\t#").trim().lowercase()
                val parts = bare.split(' ', '\t').filter { it.isNotEmpty() }
                if (parts.size >= 2 && ipToken(parts[0])) { parts.drop(1).filter(::hostName).forEach { block += it }; continue }
                if (parts.size == 1) { parts[0].removePrefix("*.").takeIf(::hostName)?.let { block += it } }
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

    /** Pure: [host] (or a parent domain) is blocked by the merged [rules] and not excepted. */
    fun blocks(rules: Active, host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        var from = 0
        var blocked = false
        while (true) {
            val hash = HostSet.hash(h, from)
            if (rules.allow.containsHash(hash)) return false
            if (!blocked && rules.block.containsHash(hash)) blocked = true
            val dot = h.indexOf('.', from)
            if (dot < 0 || dot == h.lastIndexOf('.')) return blocked
            from = dot + 1
        }
    }

    fun selectorsFor(rules: Active, pageHost: String): List<String> = selectorsFor(Rules(emptySet(), emptySet(), rules.cosmetic), pageHost)

    /** Pure: [rules] as the merged form. */
    fun activeOf(rules: List<Rules>): Active {
        val block = HostSet(rules.sumOf { it.block.size }); val allow = HostSet()
        val cos = HashMap<String, MutableList<String>>()
        rules.forEach { r -> r.block.forEach(block::add); r.allow.forEach(allow::add); r.cosmetic.forEach { (k, v) -> cos.getOrPut(k) { ArrayList() }.addAll(v) } }
        return Active(block, allow, cos)
    }

    // region state on the phone

    private fun dir(c: Context) = File(c.filesDir, "adfilters").apply { mkdirs() }
    private fun file(c: Context, id: String) = File(dir(c), "$id.txt")
    private fun index(c: Context, id: String) = File(dir(c), "$id.idx")
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The person's own lists (added by URL or from Discover). */
    fun customLists(c: Context): List<FilterList> = customCache ?: readCustom(c).also { customCache = it }
    @Volatile private var customCache: List<FilterList>? = null
    private fun readCustom(c: Context): List<FilterList> = runCatching {
        val a = org.json.JSONArray(prefs(c).getString("custom", null) ?: "[]")
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> FilterList(o.getString("id"), o.optString("name", o.getString("url")), o.getString("url"), o.optString("licence"), true, custom = true) } }
    }.getOrDefault(emptyList())

    private fun saveCustom(c: Context, lists: List<FilterList>) {
        val a = org.json.JSONArray()
        lists.forEach { l -> a.put(org.json.JSONObject().put("id", l.id).put("name", l.name).put("url", l.url).put("licence", l.licence)) }
        prefs(c).edit().putString("custom", a.toString()).apply()
        customCache = lists; loadedFor = null
    }

    fun allLists(c: Context): List<FilterList> = LISTS + customLists(c)
    private fun listById(c: Context, id: String): FilterList? = allLists(c).firstOrNull { it.id == id }

    /** Pure: a stable id for a custom list URL. */
    fun customId(url: String): String = "c_" + java.lang.Long.toHexString(HostSet.hash(url.trim()))

    /** Pure: [url] is a web address a list can be downloaded from. */
    fun listUrl(url: String): String? = url.trim().takeIf { u ->
        (u.startsWith("https://", true) || u.startsWith("http://", true)) && u.substringAfter("://").substringBefore('/').contains('.') && !u.contains(' ')
    }

    /**
     * Adds the list at [url] (named [name]) and downloads it; the list is kept only when the download is a list
     * (at least one rule). Returns the rule count.
     */
    suspend fun addCustom(c: Context, url: String, name: String? = null, licence: String = ""): Result<Int> {
        val u = listUrl(url) ?: return Result.failure(IllegalArgumentException("Not a web address"))
        val id = customId(u)
        val label = name?.trim()?.takeIf { it.isNotEmpty() } ?: u.substringAfter("://").substringBefore('?').take(60)
        val had = customLists(c)
        if (had.none { it.id == id }) saveCustom(c, had + FilterList(id, label, u, licence, true, custom = true))
        setEnabled(c, id, true)
        return refresh(c, id, force = true).onFailure { if (had.none { it.id == id }) removeCustom(c, id) }
    }

    fun removeCustom(c: Context, id: String) {
        saveCustom(c, customLists(c).filterNot { it.id == id })
        prefs(c).edit().remove("on_$id").apply()
        delete(c, id)
    }

    fun enabled(c: Context, id: String): Boolean = prefs(c).getBoolean("on_$id", listById(c, id)?.onByDefault ?: false)
    fun setEnabled(c: Context, id: String, on: Boolean) { prefs(c).edit().putBoolean("on_$id", on).apply(); loadedFor = null }

    /** The merged rules of the enabled, downloaded lists (loaded once, again after a change). */
    fun rules(c: Context): Active {
        if (loadedFor != null) return merged // every change below clears it
        val want = allLists(c).filter { enabled(c, it.id) && file(c, it.id).isFile }.map { it.id }.toSet()
        if (loadedFor == want) return merged
        synchronized(this) {
            if (loadedFor == want) return merged
            val block = HostSet(1 shl 14); val allow = HostSet()
            val cos = HashMap<String, MutableList<String>>()
            for (id in want) {
                runCatching { readIndex(c, id) ?: writeIndex(c, id, parse(file(c, id).readText())) }
                    .onSuccess { (b, a, k) -> b.forEach(block::addHash); a.forEach(allow::addHash); k.forEach { (h, v) -> cos.getOrPut(h) { ArrayList() }.addAll(v) } }
                    .onFailure { Log.w(TAG, "$id: ${it.message}") }
            }
            merged = Active(block, allow, cos)
            loadedFor = want
            if (dev.asfakul.yumeiro.BuildConfig.DEBUG) Log.i(TAG, "rules loaded lists=${want.size} block=${block.size} allow=${allow.size} cosmetic=${cos.size}")
            return merged
        }
    }

    /** The active rule count (lists only; the manual blocklist is listed apart). */
    fun ruleCount(c: Context): Int = runCatching { rules(c).count }.getOrDefault(0)

    /** One list's rule count from its index (0 when not downloaded). */
    fun ruleCount(c: Context, id: String): Int = runCatching { readIndex(c, id)?.let { (b, a, k) -> b.size + a.size + k.values.sumOf { it.size } } ?: 0 }.getOrDefault(0)

    private fun readIndex(c: Context, id: String): Triple<LongArray, LongArray, Map<String, List<String>>>? {
        val f = index(c, id)
        if (!f.isFile || f.lastModified() < file(c, id).lastModified()) return null
        java.io.DataInputStream(java.io.BufferedInputStream(f.inputStream(), 1 shl 16)).use { d ->
            if (d.readInt() != INDEX_MAGIC) return null
            val b = LongArray(d.readInt()) { d.readLong() }
            val a = LongArray(d.readInt()) { d.readLong() }
            val k = HashMap<String, List<String>>()
            repeat(d.readInt()) { val h = d.readUTF(); k[h] = List(d.readInt()) { d.readUTF() } }
            return Triple(b, a, k)
        }
    }

    private fun writeIndex(c: Context, id: String, r: Rules): Triple<LongArray, LongArray, Map<String, List<String>>> {
        val b = r.block.map { HostSet.hash(it) }.distinct().toLongArray()
        val a = r.allow.map { HostSet.hash(it) }.distinct().toLongArray()
        val tmp = File(dir(c), "$id.idx.part")
        java.io.DataOutputStream(java.io.BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { d ->
            d.writeInt(INDEX_MAGIC)
            d.writeInt(b.size); b.forEach(d::writeLong)
            d.writeInt(a.size); a.forEach(d::writeLong)
            val k = r.cosmetic.filterValues { v -> v.all { it.length < 16_000 } }
            d.writeInt(k.size); k.forEach { (h, v) -> d.writeUTF(h); d.writeInt(v.size); v.forEach(d::writeUTF) }
        }
        tmp.renameTo(index(c, id))
        return Triple(b, a, r.cosmetic)
    }

    /**
     * The browser's question for a request host: blocked by the person's manual blocklist, or by an enabled list —
     * never when the host is on the whitelist or is a verification page. Safe before anything is downloaded.
     */
    fun isBlocked(c: Context, host: String): Boolean = runCatching {
        dev.asfakul.yumeiro.online.web.WebSafety.start(c)
        if (dev.asfakul.yumeiro.online.web.WebSafety.whitelisted(host) || dev.asfakul.yumeiro.online.web.WebSafety.neverBlock(host)) return@runCatching false
        dev.asfakul.yumeiro.online.web.WebSafety.manuallyBlocked(host) || blocks(rules(c), host)
    }.getOrDefault(false)

    fun lastFetched(c: Context, id: String): Long = file(c, id).takeIf { it.isFile }?.lastModified() ?: 0L

    /** Downloads [id] again when it is older than [REFRESH_MS] (or [force]). Returns its rule count. */
    suspend fun refresh(c: Context, id: String, force: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val list = listById(c, id) ?: error("Unknown list")
            val f = file(c, id)
            if (!force && f.isFile && System.currentTimeMillis() - f.lastModified() < REFRESH_MS) return@runCatching ruleCount(c, id).takeIf { it > 0 } ?: parse(f.readText()).size
            val text = NetworkClient.get(c).newCall(Request.Builder().url(list.url).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val len = r.body.contentLength()
                require(len <= MAX_BYTES) { "The list is too big" }
                val src = r.body.source(); src.request(MAX_BYTES + 1)
                require(src.buffer.size <= MAX_BYTES) { "The list is too big" }
                src.buffer.readUtf8()
            }
            val rules = parse(text)
            val n = rules.size
            require(n > (if (list.custom) 0 else 100)) { "The download isn't a filter list" }
            val tmp = File(f.parentFile, f.name + ".part"); tmp.writeText(text)
            require(tmp.renameTo(f)) { "Couldn't save the list" }
            writeIndex(c, id, rules)
            loadedFor = null
            n
        }
    }

    /** Refreshes every enabled list that is due (skipped when automatic updates are off). Called with the add-on auto-updates. */
    suspend fun refreshDue(c: Context): List<String> {
        dev.asfakul.yumeiro.online.web.WebSafety.start(c)
        if (!dev.asfakul.yumeiro.online.web.WebSafety.autoUpdateLists.value) return emptyList()
        return allLists(c).filter { enabled(c, it.id) }.mapNotNull { l ->
            val before = lastFetched(c, l.id)
            refresh(c, l.id).getOrNull()?.takeIf { lastFetched(c, l.id) != before }?.let { l.name }
        }
    }

    /** "Update now": every enabled list, downloaded again. Returns (updated, failed names). */
    suspend fun refreshAll(c: Context): Pair<Int, List<String>> {
        var ok = 0; val bad = ArrayList<String>()
        for (l in allLists(c).filter { enabled(c, it.id) }) if (refresh(c, l.id, force = true).isSuccess) ok++ else bad += l.name
        return ok to bad
    }

    fun delete(c: Context, id: String) { file(c, id).delete(); index(c, id).delete(); loadedFor = null }

    /** The lists as rows of the add-on page. */
    fun items(c: Context): List<AddonManager.Item> = allLists(c).map { l ->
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
