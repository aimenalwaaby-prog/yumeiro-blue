/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * R28 item 39: a Legado (阅读) book source. A book source is JSON rules, no code: where to search
 * (`searchUrl` with `{{key}}` / `{{page}}`), where to browse (`exploreUrl`), and rules that pick the
 * book list, details, table of contents and chapter text out of each page (`ruleSearch`, `ruleExplore`,
 * `ruleBookInfo`, `ruleToc`, `ruleContent`). Read from the public book source format (Legado's own help
 * and published source collections); no Legado code is used. Rules run with Jsoup: Legado's default
 * `type.name.index@…@attr` syntax, `@css:`, XPath (`//…`, `@XPath:`), JSONPath (`$.…`, `@json:`), `||`
 * (first that answers), `&&` (all), `##regex##replacement`, `{{rule}}` templates and a leading `-`
 * (reverse). Sources that need Legado's JavaScript (`@js:`, `<js>`) for searching or reading are not
 * listed: Yumeiro does not run that JavaScript, and a source that half works is worse than none.
 */
data class LegadoSource(
    val name: String,
    val url: String,
    val group: String?,
    val type: Int,
    val headers: Map<String, String>,
    val searchUrl: String?,
    val explore: List<Pair<String, String>>,
    val search: Map<String, String>,
    val exploreRule: Map<String, String>,
    val info: Map<String, String>,
    val toc: Map<String, String>,
    val content: Map<String, String>,
    val version: String,
) {
    val isText get() = type == 0
    /** True when searching, the chapter list or the text needs JavaScript (see class note). */
    val needsJs: Boolean get() = listOfNotNull(searchUrl, search["bookList"], toc["chapterList"], content["content"]).any(LegadoRules::isJs)

    val id: String get() = "legado_" + MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    fun plugin(repoUrl: String, raw: JsonObject) = NovelPlugin(
        id, name, url, group?.substringBefore(',')?.trim().orEmpty(), version, repoUrl, "",
        format = NovelBackends.LEGADO, meta = raw,
    )

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        private fun JsonObject.rules(k: String): Map<String, String> = (this[k] as? JsonObject).orEmpty()
            .mapNotNull { (key, v) -> (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { key to it } }.toMap()

        fun isBookSource(o: JsonObject) = o.s("bookSourceUrl") != null && (o["ruleSearch"] is JsonObject || o["ruleContent"] is JsonObject)

        /** The source, or null when [o] isn't a book source or can't work in Yumeiro (see class note). */
        fun parse(o: JsonObject): LegadoSource? {
            if (!isBookSource(o)) return null
            val url = o.s("bookSourceUrl")!!.substringBefore('#').trim().trimEnd('/')
            if (!url.startsWith("http://") && !url.startsWith("https://")) return null
            val headers = o.s("header")?.takeUnless(LegadoRules::isJs)?.let { h ->
                runCatching { (json.parseToJsonElement(h) as JsonObject).mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull.orEmpty() } }.getOrNull()
            }.orEmpty()
            val src = LegadoSource(
                name = o.s("bookSourceName") ?: url, url = url, group = o.s("bookSourceGroup"),
                type = (o["bookSourceType"] as? JsonPrimitive)?.intOrNull ?: 0, headers = headers,
                searchUrl = o.s("searchUrl"), explore = exploreOf(o.s("exploreUrl")),
                search = o.rules("ruleSearch"), exploreRule = o.rules("ruleExplore"), info = o.rules("ruleBookInfo"),
                toc = o.rules("ruleToc"), content = o.rules("ruleContent"),
                version = o.s("lastUpdateTime") ?: o.s("customOrder") ?: "1",
            )
            if (src.needsJs || src.content["content"] == null) return null
            if (src.searchUrl == null && src.explore.isEmpty()) return null
            return src
        }

        /** `Title::url` entries split by new lines or `&&`, or a JSON list of `{title, url}`; JavaScript lists are skipped. */
        fun exploreOf(raw: String?): List<Pair<String, String>> {
            val t = raw?.trim()?.takeIf { it.isNotEmpty() && !LegadoRules.isJs(it) } ?: return emptyList()
            if (t.startsWith("[")) return runCatching {
                (json.parseToJsonElement(t) as JsonArray).mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    val u = o.s("url") ?: return@mapNotNull null
                    (o.s("title") ?: u) to u
                }
            }.getOrDefault(emptyList()).filterNot { LegadoRules.isJs(it.second) }
            return t.split(LegadoRules.lineSplit).mapNotNull { line ->
                val i = line.indexOf("::")
                if (i <= 0) return@mapNotNull null
                line.substring(0, i).trim() to line.substring(i + 2).trim()
            }.filter { it.second.isNotEmpty() && !LegadoRules.isJs(it.second) }
        }
    }
}

/** One page of a Legado request: what was fetched and from where. */
sealed interface LNode {
    data class Html(val e: Element) : LNode
    data class Js(val v: JsonElement) : LNode
}

/** A request from a Legado url: `path,{"method":"POST","body":"…","charset":"gbk","headers":{…}}`. */
data class LegadoRequest(val url: String, val method: String, val body: String?, val charset: String?, val headers: Map<String, String>)

class LegadoUnsupported(what: String) : IllegalStateException("This Legado source uses $what, which Yumeiro doesn't run")

/** Legado's rule language over Jsoup and JSON (pure, unit-tested). */
object LegadoRules {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun isJs(rule: String) = rule.contains("<js>", true) || rule.trimStart().startsWith("@js:", true) || rule.contains("java.")

    fun isJsonRule(r: String) = r.startsWith("$.") || r.startsWith("$[") || r.startsWith("@json:", true) || r.startsWith("$..")

    /** The page as a node: JSON when it is JSON, otherwise HTML parsed with [base] for links. */
    fun nodeOf(text: String, base: String): LNode {
        val t = text.trim()
        if (t.startsWith("{") || t.startsWith("[")) runCatching { return LNode.Js(json.parseToJsonElement(t)) }
        return LNode.Html(Jsoup.parse(text, base))
    }

    // region requests

    /** Fills `{{key}}`, `{{page}}` (and `{{page-1}}`-style sums), the old `searchKey` / `searchPage` and `<a,b,c>` page lists. */
    fun request(template: String, base: String, key: String?, page: Int, defaultHeaders: Map<String, String> = emptyMap()): LegadoRequest {
        if (isJs(template)) throw LegadoUnsupported("JavaScript in its links")
        var (path, opts) = splitOptions(template.trim())
        val charset = opts?.let { (it["charset"] as? JsonPrimitive)?.contentOrNull?.takeIf { c -> c.isNotBlank() } }
        val enc = charset ?: "UTF-8"
        fun encoded(k: String) = runCatching { URLEncoder.encode(k, enc) }.getOrDefault(URLEncoder.encode(k, "UTF-8"))
        fun fill(s: String, encode: Boolean): String {
            var out = s.replace(pageList) { m -> m.groupValues[1].split(',').let { l -> l.getOrElse(page - 1) { l.last() }.trim() } }
            out = out.replace(braces) { m ->
                val e = m.groupValues[1].trim()
                when {
                    e == "key" -> key?.let { if (encode) encoded(it) else it }.orEmpty()
                    e == "page" -> page.toString()
                    "page" in e -> arithmetic(e.replace("page", page.toString()))?.toString() ?: throw LegadoUnsupported("JavaScript in its links")
                    else -> throw LegadoUnsupported("JavaScript in its links")
                }
            }
            out = out.replace("searchKey", key?.let { if (encode) encoded(it) else it }.orEmpty()).replace("searchPage", page.toString())
            return out
        }
        path = fill(path, encode = true)
        val method = (opts?.get("method") as? JsonPrimitive)?.contentOrNull?.uppercase()?.takeIf { it == "POST" } ?: "GET"
        val body = (opts?.get("body"))?.let { b -> if (b is JsonPrimitive) b.contentOrNull else b.toString() }?.let { b -> fill(b, encode = !b.trimStart().startsWith("{")) }
        val headers = defaultHeaders + (opts?.get("headers") as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull.orEmpty() }
        return LegadoRequest(absolute(base, path), method, body, charset, headers)
    }

    /** `path,{options}`: the options are the last `,{` that starts a JSON object. */
    fun splitOptions(s: String): Pair<String, JsonObject?> {
        var i = s.lastIndexOf(",{")
        while (i > 0) {
            val o = runCatching { json.parseToJsonElement(s.substring(i + 1)) as? JsonObject }.getOrNull()
            if (o != null) return s.substring(0, i) to o
            i = s.lastIndexOf(",{", i - 1)
        }
        return s to null
    }

    /** + - * / and parentheses over whole numbers (enough for `(page-1)*20`). */
    fun arithmetic(e: String): Long? {
        val t = e.replace(" ", "")
        if (t.isEmpty() || t.any { it !in "0123456789+-*/()" }) return null
        var i = 0
        fun expr(): Long? {
            fun factor(): Long? {
                if (i < t.length && t[i] == '(') { i++; val v = expr(); if (i < t.length && t[i] == ')') i++ else return null; return v }
                if (i < t.length && t[i] == '-') { i++; return factor()?.let { -it } }
                val s = i; while (i < t.length && t[i].isDigit()) i++
                return t.substring(s, i).toLongOrNull()
            }
            fun term(): Long? {
                var v = factor() ?: return null
                while (i < t.length && (t[i] == '*' || t[i] == '/')) { val op = t[i++]; val r = factor() ?: return null; v = if (op == '*') v * r else if (r == 0L) return null else v / r }
                return v
            }
            var v = term() ?: return null
            while (i < t.length && (t[i] == '+' || t[i] == '-')) { val op = t[i++]; val r = term() ?: return null; v = if (op == '+') v + r else v - r }
            return v
        }
        return expr()?.takeIf { i == t.length }
    }

    fun absolute(base: String, link: String): String {
        val l = link.trim()
        if (l.startsWith("http://") || l.startsWith("https://")) return l
        if (l.startsWith("//")) return (runCatching { URI(base).scheme }.getOrNull() ?: "https") + ":" + l
        return runCatching { URI(base).resolve(l.replace(" ", "%20")).toString() }.getOrElse { base.trimEnd('/') + "/" + l.trimStart('/') }
    }

    // endregion

    // region rules

    private fun <T> alternatives(rule: String, f: (String) -> List<T>): List<T> {
        if ("||" in rule) { for (r in rule.split("||")) { val x = f(r.trim()); if (x.isNotEmpty()) return x }; return emptyList() }
        if ("&&" in rule) return rule.split("&&").flatMap { f(it.trim()) }
        if ("%%" in rule) return rule.split("%%").flatMap { f(it.trim()) }
        return f(rule)
    }

    internal val lineSplit = Regex("\\n|&&")
    internal val charsetMeta = Regex("charset\\s*=\\s*[\"']?([\\w-]+)", RegexOption.IGNORE_CASE)
    internal val kindSplit = Regex("[,，\\n]")
    private val pageList = Regex("<([^<>]*,[^<>]*)>")
    private val braces = Regex("\\{\\{([^{}]*)\\}\\}")
    private val bracesLazy = Regex("\\{\\{(.*?)\\}\\}")
    private val jsonInline = Regex("\\{(\\$\\.[^}]+)\\}")
    private val group = Regex("\\$(\\d)")
    private val xpathTail = Regex("^(.*)/(@[\\w-]+|text\\(\\))$")
    private val pickTail = Regex("\\[([-!0-9:,\\s]+)]$")
    private val put = Regex("@put:\\{[^}]*\\}", RegexOption.IGNORE_CASE)

    private fun clean(raw: String): String = raw.replace(put, "").trim().let { if (it.startsWith("@@")) it.drop(2) else it }

    /** A list rule (`bookList`, `chapterList`): the nodes it selects. A leading `-` reverses the list. */
    fun list(node: LNode, raw: String?): List<LNode> {
        var rule = clean(raw ?: return emptyList())
        if (rule.isEmpty()) return emptyList()
        if (isJs(rule)) throw LegadoUnsupported("JavaScript rules")
        if (rule.startsWith(":")) throw LegadoUnsupported("regular-expression lists")
        var reverse = false
        if (rule.startsWith("-")) { reverse = true; rule = rule.drop(1) }
        if (rule.startsWith("+")) rule = rule.drop(1)
        val out = alternatives(rule.substringBefore("##")) { r -> listOnce(node, r) }
        return if (reverse) out.asReversed() else out
    }

    private fun listOnce(node: LNode, r0: String): List<LNode> {
        val r = r0.trim()
        if (r.isEmpty()) return emptyList()
        return when (node) {
            is LNode.Js -> if (r.startsWith("@css:", true) || r.startsWith("//")) emptyList()
                else jsonSelect(node.v, jsonPath(r)).flatMap { if (it is JsonArray && !r.endsWith("]")) it.toList() else listOf(it) }.map { LNode.Js(it) }
            is LNode.Html -> when {
                isJsonRule(r) -> emptyList()
                r.startsWith("@css:", true) -> node.e.select(r.drop(5).trim()).map { LNode.Html(it) }
                r.startsWith("@xpath:", true) -> node.e.selectXpath(rel(node.e, r.drop(7).trim())).map { LNode.Html(it) }
                r.startsWith("/") -> node.e.selectXpath(rel(node.e, r)).map { LNode.Html(it) }
                else -> r.split('@').filter { it.isNotBlank() }.fold(listOf(node.e)) { els, seg -> segment(els, seg) }.map { LNode.Html(it) }
            }
        }
    }

    /** A value rule (`name`, `bookUrl`, `content`): its text, or null when it selects nothing. */
    fun string(node: LNode, raw: String?, base: String = ""): String? {
        var rule = clean(raw ?: return null)
        if (rule.isEmpty()) return null
        if (isJs(rule)) throw LegadoUnsupported("JavaScript rules")
        if ("{{" in rule && "}}" in rule) return template(node, rule, base)
        if (node is LNode.Js && jsonInline.containsMatchIn(rule)) return rule.replace(jsonInline) { m -> string(node, m.groupValues[1], base).orEmpty() }
        val hash = rule.indexOf("##")
        val body = if (hash >= 0) rule.substring(0, hash) else rule
        var s = alternatives(body) { r -> valuesOnce(node, r.trim(), base) }.joinToString("\n").trim()
        if (hash >= 0) s = replace(s, rule.substring(hash + 2))
        return s.takeIf { it.isNotEmpty() }
    }

    /** `pattern##replacement` (the part after the first `##`); a trailing `###` replaces the first match only. No replacement removes the matches. */
    fun replace(s: String, spec0: String): String {
        val firstOnly = spec0.endsWith("###")
        val spec = if (firstOnly) spec0.dropLast(3) else spec0
        val pattern = spec.substringBefore("##")
        val replacement = if ("##" in spec) spec.substringAfter("##") else ""
        if (pattern.isEmpty()) return s
        val re = runCatching { dev.asfakul.yumeiro.text.RegexCache.get(pattern) }.getOrNull() ?: return s
        fun sub(m: MatchResult) = replacement.replace(group) { g -> m.groupValues.getOrElse(g.groupValues[1].toInt()) { "" } }
        // Legado's "first only" keeps just the replaced first match (it is used to pull one value out of a text).
        return if (firstOnly) re.find(s)?.let(::sub).orEmpty() else s.replace(re) { sub(it) }
    }

    private fun template(node: LNode, rule: String, base: String): String? {
        val out = rule.replace(bracesLazy) { m ->
            val inner = m.groupValues[1].trim()
            val ruleLike = isJsonRule(inner) || inner.startsWith("@css:", true) || inner.startsWith("@@") || inner.startsWith("//") || inner.startsWith("@xpath:", true) || inner.contains('@')
            if (!ruleLike) throw LegadoUnsupported("JavaScript rules")
            string(node, inner, base).orEmpty()
        }
        return out.trim().takeIf { it.isNotEmpty() }
    }

    private val attrs = setOf("text", "textnodes", "owntext", "html", "all", "href", "src")

    private fun valuesOnce(node: LNode, r: String, base: String): List<String> {
        if (r.isEmpty()) return emptyList()
        return when (node) {
            is LNode.Js -> if (r.startsWith("@css:", true)) emptyList() else jsonSelect(node.v, jsonPath(r)).mapNotNull { v ->
                when (v) { is JsonNull -> null; is JsonPrimitive -> v.contentOrNull; is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString("\n"); else -> v.toString() }
            }
            is LNode.Html -> {
                val e = node.e
                when {
                    isJsonRule(r) -> emptyList()
                    r.startsWith("@css:", true) -> {
                        val body = r.drop(5).trim()
                        val at = body.lastIndexOf('@')
                        if (at < 0) e.select(body).map { it.text() } else attr(e.select(body.substring(0, at)).toList(), body.substring(at + 1))
                    }
                    r.startsWith("@xpath:", true) || r.startsWith("/") -> xpathValues(e, if (r.startsWith("/")) r else r.drop(7).trim())
                    else -> {
                        val segs = r.split('@').filter { it.isNotBlank() }
                        if (segs.isEmpty()) emptyList()
                        else if (segs.size == 1) if (segs[0].lowercase() in attrs) attr(listOf(e), segs[0]) else segment(listOf(e), segs[0]).map { it.text() }
                        else attr(segs.dropLast(1).fold(listOf(e)) { els, seg -> segment(els, seg) }, segs.last())
                    }
                }
            }
        }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** XPath from an item reads inside that item (as in Legado): `//a` on a list entry is `.//a`, not the whole page. */
    private fun rel(e: Element, x: String): String = if (e is org.jsoup.nodes.Document || !x.startsWith("/")) x else ".$x"

    private fun xpathValues(e: Element, x0: String): List<String> {
        val x = rel(e, x0)
        val m = xpathTail.find(x)
        if (m == null) return e.selectXpath(x).map { it.text() }
        val els = if (m.groupValues[1].isEmpty()) listOf(e) else e.selectXpath(m.groupValues[1]).toList()
        val last = m.groupValues[2]
        return if (last == "text()") els.map { it.ownText() } else attr(els, last.drop(1))
    }

    private fun attr(els: List<Element>, name: String): List<String> = when (name.lowercase()) {
        "text" -> els.map { it.text() }
        "textnodes" -> els.map { el -> el.textNodes().map { it.text().trim() }.filter { it.isNotEmpty() }.joinToString("\n") }
        "owntext" -> els.map { it.ownText() }
        "html" -> els.map { el -> el.clone().also { c -> c.select("script,style").remove() }.html() }
        "all" -> els.map { it.outerHtml() }
        else -> els.map { el -> el.absUrl(name).ifEmpty { el.attr(name) } }
    }

    /** One `type.name.index` step (class / id / tag / text / children), or a CSS selector when it isn't one. */
    fun segment(els: List<Element>, seg0: String): List<Element> {
        var seg = seg0.trim()
        var pick: String? = null
        pickTail.find(seg)?.let { m -> pick = m.groupValues[1]; seg = seg.substring(0, m.range.first) }
        val parts = seg.split('.')
        val type = parts[0]
        if (type !in setOf("class", "id", "tag", "text", "children")) {
            val found = els.flatMap { it.select(seg) }
            return pick?.let { indexed(found, it) } ?: found
        }
        var name = parts.getOrElse(1) { "" }
        var excl = false
        if (pick == null && parts.size >= 3) pick = parts[2]
        if (pick == null && '!' in name) { pick = name.substringAfter('!'); name = name.substringBefore('!'); excl = true }
        if (pick == null && type == "children" && parts.size == 2 && parts[1].trimStart('-').all(Char::isDigit)) pick = parts[1]
        return els.flatMap { el ->
            val found: List<Element> = when (type) {
                "class" -> el.getElementsByClass(name).toList()
                "id" -> listOfNotNull(el.getElementById(name))
                "tag" -> el.getElementsByTag(name).toList()
                "text" -> el.getElementsContainingOwnText(name).toList()
                else -> el.children().toList()
            }
            pick?.let { indexed(found, if (excl) "!$it" else it) } ?: found
        }
    }

    /** `0`, `-1`, `!0` (all but), `1:3`, `0,2,-1`. */
    fun indexed(list: List<Element>, spec0: String): List<Element> {
        var spec = spec0.replace(" ", "")
        if (spec.isEmpty()) return list
        val excl = spec.startsWith("!")
        if (excl) spec = spec.drop(1)
        val n = list.size
        val idx = LinkedHashSet<Int>()
        for (p in spec.split(',').filter { it.isNotEmpty() }) {
            if (':' in p) {
                val (a, b) = p.split(':', limit = 2)
                val s = (a.toIntOrNull() ?: 0).let { if (it < 0) n + it else it }
                val e = (b.toIntOrNull() ?: (n - 1)).let { if (it < 0) n + it else it }
                if (s <= e) (s..e).forEach(idx::add) else (s downTo e).forEach(idx::add)
            } else p.toIntOrNull()?.let { idx += if (it < 0) n + it else it }
        }
        val valid = idx.filter { it in 0 until n }
        return if (excl) list.filterIndexed { i, _ -> i !in valid } else valid.map { list[it] }
    }

    // endregion

    // region JSONPath (the subset Legado sources use)

    private fun jsonPath(r: String): String {
        var p = r.trim()
        if (p.startsWith("@json:", true)) p = p.drop(6).trim()
        if (!p.startsWith("$")) p = "$.$p"
        return p
    }

    /** `$.a.b`, `$..a`, `$.a[0]`, `$.a[-1]`, `$.a[*]`, `$['a']`, `$.a[1:3]`. */
    fun jsonSelect(root: JsonElement, path: String): List<JsonElement> {
        var cur = listOf(root)
        var i = if (path.startsWith("$")) 1 else 0
        val p = path
        while (i < p.length && cur.isNotEmpty()) {
            when {
                p.startsWith("..", i) -> {
                    i += 2
                    val s = i; while (i < p.length && p[i] != '.' && p[i] != '[') i++
                    val key = p.substring(s, i)
                    cur = cur.flatMap { deep(it, key) }
                }
                p[i] == '.' -> {
                    i++
                    val s = i; while (i < p.length && p[i] != '.' && p[i] != '[') i++
                    val key = p.substring(s, i)
                    cur = if (key == "*") cur.flatMap { children(it) } else cur.mapNotNull { (it as? JsonObject)?.get(key) }
                }
                p[i] == '[' -> {
                    val end = p.indexOf(']', i).takeIf { it > 0 } ?: return emptyList()
                    val inner = p.substring(i + 1, end).trim()
                    i = end + 1
                    cur = when {
                        inner == "*" -> cur.flatMap { children(it) }
                        inner.startsWith("'") || inner.startsWith("\"") -> cur.mapNotNull { (it as? JsonObject)?.get(inner.trim('\'', '"')) }
                        inner.startsWith("?") -> return emptyList()
                        ':' in inner || ',' in inner -> cur.flatMap { e ->
                            val a = e as? JsonArray ?: return@flatMap emptyList()
                            val n = a.size
                            if (':' in inner) {
                                val (x, y) = inner.split(':', limit = 2)
                                val s = (x.toIntOrNull() ?: 0).let { if (it < 0) n + it else it }.coerceIn(0, n)
                                val t = (y.toIntOrNull() ?: n).let { if (it < 0) n + it else it }.coerceIn(0, n)
                                if (s < t) a.subList(s, t) else emptyList()
                            } else inner.split(',').mapNotNull { it.trim().toIntOrNull()?.let { k -> a.getOrNull(if (k < 0) n + k else k) } }
                        }
                        else -> inner.toIntOrNull()?.let { k -> cur.mapNotNull { e -> (e as? JsonArray)?.let { a -> a.getOrNull(if (k < 0) a.size + k else k) } } } ?: emptyList()
                    }
                }
                else -> return emptyList()
            }
        }
        return cur
    }

    private fun children(e: JsonElement): List<JsonElement> = when (e) { is JsonArray -> e.toList(); is JsonObject -> e.values.toList(); else -> emptyList() }

    private fun deep(e: JsonElement, key: String): List<JsonElement> = when (e) {
        is JsonObject -> (if (key == "*") e.values.toList() else listOfNotNull(e[key])) + e.values.flatMap { deep(it, key) }
        is JsonArray -> e.flatMap { deep(it, key) }
        else -> emptyList()
    }

    // endregion
}
