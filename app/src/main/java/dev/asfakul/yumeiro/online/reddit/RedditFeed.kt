/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.net.URLEncoder

/**
 * r33 item 33: Reddit's posts inside Yumeiro. The listing JSON needs Reddit's approval now (see [RedditWeb]), but
 * Reddit still publishes every listing, multireddit and search as an Atom feed (`.rss`) for anyone. This reads those
 * feeds: the saved subreddits together (`/r/a+b+c/`), one subreddit, Popular, and search, in any sort (Top with its
 * time range). The browser's Reddit cookies go along, so a person signed in on reddit.com in Yumeiro gets the same
 * answer the site gives them. Addresses and the parser are pure and unit-tested.
 */
object RedditFeed {
    enum class Time(val path: String) { DAY("day"), WEEK("week"), MONTH("month"), YEAR("year"), ALL("all") }

    data class Post(
        val id: String, val title: String, val author: String?, val sub: String?, val permalink: String,
        val published: Long, val thumb: String?, val link: String?, val snippet: String,
    )

    class FeedError(val code: Int) : java.io.IOException("Reddit feed HTTP $code")

    private fun root() = RedditWeb.base.trimEnd('/')

    /** The saved subreddits as one feed (or one subreddit, or popular) in [sort]; Top uses [time]. */
    fun feedUrl(subs: List<String>, sort: RedditWeb.Sort, time: Time = Time.DAY): String {
        val names = subs.mapNotNull { RedditWeb.nameOf(it) }.ifEmpty { listOf("popular") }.joinToString("+")
        val path = if (sort == RedditWeb.Sort.HOT) "" else sort.path + "/"
        return root() + "/r/" + names + "/" + path + ".rss" + (if (sort == RedditWeb.Sort.TOP) "?t=" + time.path else "")
    }

    /** Reddit search as a feed, in the matching search order. */
    fun searchUrl(query: String, sort: RedditWeb.Sort, time: Time = Time.ALL): String? {
        val q = query.trim().ifEmpty { return null }
        val order = when (sort) { RedditWeb.Sort.HOT -> "hot"; RedditWeb.Sort.NEW -> "new"; RedditWeb.Sort.TOP -> "top"; RedditWeb.Sort.RISING -> "relevance" }
        return root() + "/search.rss?q=" + URLEncoder.encode(q, "UTF-8") + "&sort=" + order + (if (sort == RedditWeb.Sort.TOP) "&t=" + time.path else "")
    }

    /** "r/name" or a reddit.com subreddit address typed into search: that subreddit; otherwise null (a word search). */
    fun subOf(query: String): String? {
        val q = query.trim()
        val looks = q.startsWith("r/", true) || q.startsWith("/r/", true) || q.contains("reddit.com/r/", true)
        return if (looks) RedditWeb.nameOf(q) else null
    }

    private val tagRx = Regex("<[^>]+>")
    private val spaceRx = Regex("\\s+")
    private val linkRx = Regex("""<a href="([^"]+)">\[link]</a>""")
    private val imgRx = Regex("""<img src="([^"]+)"""")
    private val mdRx = Regex("""<div class="md">(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
    private val idRx = Regex("t3_[a-z0-9]+")

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    /** Plain text of the post's own body (self posts), first ~220 characters. */
    internal fun snippet(html: String): String {
        val md = mdRx.find(html)?.groupValues?.get(1) ?: return ""
        return unescape(md.replace(tagRx, " ")).replace(spaceRx, " ").trim().take(220)
    }

    internal fun linkOf(html: String): String? = linkRx.find(html)?.groupValues?.get(1)?.let(::unescape)

    /** Parses a Reddit Atom feed. Entries without a title or link are skipped. */
    fun parse(xml: String): List<Post> {
        val p = android.util.Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(java.io.StringReader(xml))
        val out = ArrayList<Post>()
        var inEntry = false
        var inAuthor = false
        var id = ""; var title = ""; var author: String? = null; var sub: String? = null; var link = ""; var date = ""; var thumb: String? = null; var content = ""
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "entry" -> { inEntry = true; id = ""; title = ""; author = null; sub = null; link = ""; date = ""; thumb = null; content = "" }
                    "author" -> inAuthor = true
                    "name" -> if (inEntry && inAuthor) author = p.nextText().trim().removePrefix("/u/")
                    "id" -> if (inEntry) id = p.nextText().trim()
                    "title" -> if (inEntry) title = p.nextText().trim()
                    "published" -> if (inEntry) date = p.nextText().trim()
                    "updated" -> if (inEntry && date.isEmpty()) date = p.nextText().trim()
                    "content" -> if (inEntry) content = p.nextText()
                    "link" -> if (inEntry) p.getAttributeValue(null, "href")?.let { link = it }
                    "category" -> if (inEntry) sub = p.getAttributeValue(null, "term")
                    "media:thumbnail" -> if (inEntry) thumb = p.getAttributeValue(null, "url")
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "author" -> inAuthor = false
                    "entry" -> {
                        inEntry = false
                        if (title.isNotBlank() && link.isNotBlank()) {
                            val l = linkOf(content)?.takeIf { !it.contains("/comments/") }
                            out += Post(
                                idRx.find(id)?.value ?: id.ifBlank { link }, unescape(title), author, sub, link, parseDate(date),
                                thumb ?: imgRx.find(content)?.groupValues?.get(1)?.let(::unescape), l, snippet(content),
                            )
                        }
                    }
                }
            }
            ev = p.next()
        }
        return out
    }

    internal fun parseDate(s: String): Long = runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrDefault(0L)

    /** "5m", "3h", "2d" — the age Reddit shows. */
    fun age(published: Long, now: Long = System.currentTimeMillis()): String {
        if (published <= 0) return ""
        val m = ((now - published) / 60_000).coerceAtLeast(0)
        return when { m < 60 -> "${m}m"; m < 24 * 60 -> "${m / 60}h"; m < 365L * 24 * 60 -> "${m / (24 * 60)}d"; else -> "${m / (365L * 24 * 60)}y" }
    }

    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 Yumeiro"
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Post>>>()
    private const val CACHE_MS = 3 * 60_000L

    fun cached(url: String, now: Long = System.currentTimeMillis()): List<Post>? = cache[url]?.takeIf { now - it.first < CACHE_MS }?.second

    fun forget() = cache.clear()

    /** Reads one feed (blocking). A 429 (Reddit's "slow down") is retried once after a short pause. */
    fun load(client: OkHttpClient, url: String): List<Post> {
        val cookie = runCatching { android.webkit.CookieManager.getInstance().getCookie(RedditWeb.base) }.getOrNull()
        fun once(): Pair<Int, String> {
            val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/atom+xml, application/xml;q=0.9, */*;q=0.5")
                .apply { if (!cookie.isNullOrBlank()) header("Cookie", cookie) }.build()
            return client.newCall(req).execute().use { r -> r.code to (if (r.isSuccessful) r.body.string() else "") }
        }
        var (code, body) = once()
        if (code == 429) { Thread.sleep(1_500); once().let { code = it.first; body = it.second } }
        if (code !in 200..299) throw FeedError(code)
        return parse(body).also { cache[url] = System.currentTimeMillis() to it }
    }
}
