/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import java.net.URLEncoder

/**
 * r31 §12: Reddit opens as the real website in Yumeiro's browser.
 *
 * Why not a feed of its own any more: Reddit blocks unsigned requests to its listing JSON ("blocked due to a network
 * policy", HTTP 403, from home networks too), and since November 2025 every Data API client needs Reddit's approval
 * (new requests closed on 31 October 2026). The site itself works for everyone, signed in or not, and Yumeiro's
 * browser plays the page's videos in Yumeiro's player. This object only builds addresses. Pure, unit-tested.
 */
object RedditWeb {
    private val redditHost = Regex("""(?i)^(?:https?://)?(?:(?:www|old|new|m|np|sh)\.)?reddit\.com""")
    private val subName = Regex("^[A-Za-z0-9][A-Za-z0-9_]{1,20}$")
    private val hostOnly = Regex("""(?i)^(?:[a-z0-9-]+\.)*reddit\.com$""")
    const val SITE = "https://www.reddit.com"
    /** Tests point this at a local server. */
    @Volatile var base: String = SITE

    enum class Sort(val path: String) { HOT("hot"), NEW("new"), TOP("top"), RISING("rising") }

    /** Subreddit names as typed: "r/Anime", "/r/anime/", "https://www.reddit.com/r/anime/hot" → "anime"; null when not a name. */
    fun nameOf(input: String): String? {
        var s = input.trim()
        redditHost.find(s)?.let { s = s.substring(it.range.last + 1) }
        s = s.trim('/').removePrefix("r/").removePrefix("R/").substringBefore('/').substringBefore('?')
        return s.takeIf { subName.matches(it) }
    }

    private fun root() = base.trimEnd('/')

    /** A subreddit in [sort] order. */
    fun subUrl(sub: String, sort: Sort): String = root() + "/r/" + sub + "/" + sort.path + "/"

    /** The person's home feed (Reddit's own picks when signed out). */
    fun homeUrl(): String = root() + "/"

    fun popularUrl(sort: Sort): String = subUrl("popular", sort)

    fun loginUrl(): String = root() + "/login/"

    /** What the search box opens: "r/name" goes to that subreddit, anything else searches Reddit. Null when blank. */
    fun searchUrl(query: String, sort: Sort): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        val looksLikeSub = q.startsWith("r/", true) || q.startsWith("/r/", true) || redditHost.containsMatchIn(q)
        if (looksLikeSub) nameOf(q)?.let { return subUrl(it, sort) }
        return root() + "/search/?q=" + URLEncoder.encode(q, "UTF-8")
    }

    /** True for reddit.com and its subdomains (the browser tab Reddit owns). */
    fun isReddit(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
        val b = runCatching { java.net.URI(base).host }.getOrNull()
        return hostOnly.matches(host) || (b != null && host.equals(b, true))
    }
}
