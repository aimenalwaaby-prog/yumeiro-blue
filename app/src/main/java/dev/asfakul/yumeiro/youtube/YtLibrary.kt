/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** r36 B7 (#74-7): a channel the user follows in Yumeiro (local, no YouTube account needed). */
data class YtSub(val url: String, val name: String, val avatar: String?, val at: Long)

/** r36 B7 (#74-7): one of the user's own video playlists. */
data class YtUserPlaylist(val id: String, val name: String, val items: List<YtItem>)

/**
 * r36 B7 (#74-7): "subscribe to channels (something similar) and make a playlist of YT videos". Kept on the
 * phone, per profile ([dev.asfakul.yumeiro.profiles.Profiles.prefsName]), the way NewPipe keeps local
 * subscriptions and local playlists (behaviour only). Nothing is sent to YouTube.
 */
object YtSubs {
    private const val PREFS = "yt_library"
    private const val KEY = "subs"
    private const val MAX = 200

    private val _items = MutableStateFlow<List<YtSub>>(emptyList())
    val items: StateFlow<List<YtSub>> = _items.asStateFlow()
    @Volatile private var loaded = false

    @Synchronized fun load(context: Context): List<YtSub> {
        if (!loaded) {
            loaded = true
            _items.value = decode(prefs(context).getString(KEY, null))
        }
        return _items.value
    }

    fun isSubscribed(context: Context, url: String?): Boolean =
        url != null && load(context).any { same(it.url, url) }

    /** Subscribes (newest first) or unsubscribes [url]; returns true when it is subscribed now. */
    @Synchronized fun toggle(context: Context, url: String, name: String, avatar: String?): Boolean {
        val cur = load(context)
        val on = cur.none { same(it.url, url) }
        save(context, if (on) (listOf(YtSub(url, name, avatar, System.currentTimeMillis())) + cur).take(MAX) else cur.filterNot { same(it.url, url) })
        return on
    }

    /** The newest uploads of every followed channel, newest first (best effort: a channel that fails is skipped). */
    suspend fun feed(context: Context, perChannel: Int = 6, maxChannels: Int = 30): List<YtItem> = withContext(Dispatchers.IO) {
        val subs = load(context).take(maxChannels)
        val gate = Semaphore(4)
        val lists = coroutineScope {
            subs.map { s ->
                async { gate.withPermit { runCatching { YouTube.channelTab(context, s.url, "videos").items.take(perChannel) }.getOrDefault(emptyList()) } }
            }.awaitAll()
        }
        mergeFeed(lists)
    }

    /**
     * Interleaves the channels' lists by their position (each list is newest first already, and YouTube's
     * "3 days ago" text is too rough to sort on), so one busy channel never fills the whole feed.
     */
    internal fun mergeFeed(lists: List<List<YtItem>>): List<YtItem> {
        val out = ArrayList<YtItem>()
        val seen = HashSet<String>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) for (l in lists) l.getOrNull(i)?.let { if (seen.add(it.id)) out += it }
        return out
    }

    /** Channel links come as /channel/UC…, /@handle or with a trailing slash; compare them loosely. */
    internal fun same(a: String, b: String): Boolean = norm(a) == norm(b)
    private fun norm(u: String) = u.trim().removeSuffix("/").substringBefore('?').replace("://m.", "://www.").lowercase()

    private fun save(context: Context, list: List<YtSub>) {
        _items.value = list
        prefs(context).edit().putString(KEY, encode(list)).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE)

    internal fun encode(list: List<YtSub>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("u", it.url).put("n", it.name).put("a", it.avatar ?: "").put("t", it.at)) }
    }.toString()

    internal fun decode(raw: String?): List<YtSub> {
        if (raw.isNullOrBlank()) return emptyList()
        val a = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val u = o.optString("u").ifBlank { null } ?: return@mapNotNull null
            YtSub(u, o.optString("n"), o.optString("a").ifBlank { null }, o.optLong("t"))
        }
    }

    internal fun unloadForTests() { loaded = false; _items.value = emptyList() }
}

/** r36 B7 (#74-7): the user's own YouTube video playlists (local, per profile). */
object YtPlaylists {
    private const val PREFS = "yt_library"
    private const val KEY = "playlists"
    const val MAX_ITEMS = 500

    private val _items = MutableStateFlow<List<YtUserPlaylist>>(emptyList())
    val items: StateFlow<List<YtUserPlaylist>> = _items.asStateFlow()
    @Volatile private var loaded = false

    @Synchronized fun load(context: Context): List<YtUserPlaylist> {
        if (!loaded) {
            loaded = true
            _items.value = decode(prefs(context).getString(KEY, null))
        }
        return _items.value
    }

    /** A new playlist (name trimmed, blank refused); [first] goes in it when given. */
    @Synchronized fun create(context: Context, name: String, first: YtItem? = null): YtUserPlaylist? {
        val n = name.trim().take(60).ifBlank { return null }
        val p = YtUserPlaylist("p" + System.currentTimeMillis().toString(36) + (load(context).size), n, listOfNotNull(first?.let(::clean)))
        save(context, load(context) + p)
        return p
    }

    fun contains(context: Context, playlistId: String, videoId: String): Boolean =
        load(context).firstOrNull { it.id == playlistId }?.items?.any { it.id == videoId } == true

    /** Adds [item] at the end, or removes it when it is in the list already; returns true when it is in now. */
    @Synchronized fun toggle(context: Context, playlistId: String, item: YtItem): Boolean {
        var inNow = false
        update(context, playlistId) { p ->
            if (p.items.any { it.id == item.id }) p.copy(items = p.items.filterNot { it.id == item.id })
            else { inNow = true; p.copy(items = (p.items + clean(item)).takeLast(MAX_ITEMS)) }
        }
        return inNow
    }

    @Synchronized fun remove(context: Context, playlistId: String, videoId: String) =
        update(context, playlistId) { p -> p.copy(items = p.items.filterNot { it.id == videoId }) }

    @Synchronized fun rename(context: Context, playlistId: String, name: String) {
        val n = name.trim().take(60).ifBlank { return }
        update(context, playlistId) { it.copy(name = n) }
    }

    /** Deletes the playlist and returns it, for Undo through [restore]. */
    @Synchronized fun delete(context: Context, playlistId: String): Pair<Int, YtUserPlaylist>? {
        val cur = load(context)
        val i = cur.indexOfFirst { it.id == playlistId }.takeIf { it >= 0 } ?: return null
        save(context, cur.filterNot { it.id == playlistId })
        return i to cur[i]
    }

    @Synchronized fun restore(context: Context, at: Int, p: YtUserPlaylist) {
        val cur = load(context).filterNot { it.id == p.id }.toMutableList()
        cur.add(at.coerceIn(0, cur.size), p)
        save(context, cur)
    }

    private fun update(context: Context, id: String, f: (YtUserPlaylist) -> YtUserPlaylist) {
        val cur = load(context)
        if (cur.none { it.id == id }) return
        save(context, cur.map { if (it.id == id) f(it) else it })
    }

    /** Videos only (a song belongs in a Music playlist); the stored copy is the plain card data. */
    private fun clean(item: YtItem) = item.copy(music = false)

    private fun save(context: Context, list: List<YtUserPlaylist>) {
        _items.value = list
        prefs(context).edit().putString(KEY, encode(list)).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE)

    internal fun encode(list: List<YtUserPlaylist>): String = JSONArray().apply {
        list.forEach { p -> put(JSONObject().put("id", p.id).put("n", p.name).put("v", JSONArray(YtHistory.encode(p.items)))) }
    }.toString()

    internal fun decode(raw: String?): List<YtUserPlaylist> {
        if (raw.isNullOrBlank()) return emptyList()
        val a = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { null } ?: return@mapNotNull null
            YtUserPlaylist(id, o.optString("n"), YtHistory.decode(o.optJSONArray("v")?.toString()))
        }
    }

    internal fun unloadForTests() { loaded = false; _items.value = emptyList() }
}
