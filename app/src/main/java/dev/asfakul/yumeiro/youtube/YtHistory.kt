/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Local-only "recently watched / played on YouTube" list (no account, nothing leaves the device). */
object YtHistory {
    private const val PREFS = "yt_history"
    private const val KEY = "items"
    private const val MAX = 60

    private val _items = MutableStateFlow<List<YtItem>>(emptyList())
    val items: StateFlow<List<YtItem>> = _items.asStateFlow()
    @Volatile private var loaded = false

    fun load(context: Context): List<YtItem> {
        if (!loaded) {
            loaded = true
            val raw = context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE).getString(KEY, null)
            _items.value = runCatching { decode(raw) }.getOrDefault(emptyList())
        }
        return _items.value
    }

    /** F12-HIST: one background lane for history writes, so taps stay in order and never read the disk on main. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val lane = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1))

    /**
     * F12-HIST: what screens call. The first [add] reads the saved list from disk and every add encodes JSON;
     * on the main thread that froze a Shorts swipe (StrictMode DiskReadViolation, device run 44910278641).
     * Flag f12_history_off_main (kill switch: off = the old in-place add).
     */
    fun record(context: Context, item: YtItem) {
        val app = context.applicationContext
        if (!dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.HISTORY_OFF_MAIN)) { add(app, item); return }
        lane.launch { runCatching { add(app, item) } }
    }

    fun add(context: Context, item: YtItem) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        load(context)
        if (!item.music) dev.asfakul.yumeiro.player.LastPlayed.markYouTube(context, item.id)
        // BUG-2 (E3): keep the channel link learned earlier when the new copy has none.
        val old = _items.value.firstOrNull { it.id == item.id }
        val kept = if (item.channelUrl == null && old?.channelUrl != null) item.copy(channelUrl = old.channelUrl, channelAvatar = item.channelAvatar ?: old.channelAvatar) else item
        val next = (listOf(kept) + _items.value.filterNot { it.id == item.id }).take(MAX)
        _items.value = next
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE).edit().putString(KEY, encode(next)).apply()
    }

    /** BUG-2 (E3): the watch page learned the channel of [id]; history cards can open it now. */
    fun learnChannel(context: Context, id: String, channelUrl: String?, avatar: String?) {
        if (channelUrl.isNullOrBlank()) return
        load(context)
        val cur = _items.value
        val i = cur.indexOfFirst { it.id == id && it.channelUrl == null }
        if (i < 0) return
        val next = cur.toMutableList().also { it[i] = it[i].copy(channelUrl = channelUrl, channelAvatar = it[i].channelAvatar ?: avatar) }
        _items.value = next
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE).edit().putString(KEY, encode(next)).apply()
    }

    /**
     * r36 B5 (#62-5): drops the entries matching [pred] (one song, or every song for Clear) and returns the list
     * before, for Undo through [restore]. Video entries stay unless [pred] picks them.
     */
    @Synchronized fun removeWhere(context: Context, pred: (YtItem) -> Boolean): List<YtItem> {
        load(context)
        val before = _items.value
        val next = before.filterNot(pred)
        if (next.size != before.size) save(context, next)
        return before
    }

    @Synchronized fun restore(context: Context, snapshot: List<YtItem>) { load(context); save(context, snapshot.take(MAX)) }

    private fun save(context: Context, list: List<YtItem>) {
        _items.value = list
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE).edit().putString(KEY, encode(list)).apply()
    }

    fun clear(context: Context) {
        // R28 item 40: YouTube plays leave Home's Most played with the history.
        runCatching { dev.asfakul.yumeiro.data.PlayCounts.forget(context) { it.kind == dev.asfakul.yumeiro.data.PlayCounts.Kind.YOUTUBE } }
        _items.value = emptyList()
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    internal fun encode(list: List<YtItem>): String = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("id", it.id).put("url", it.url).put("t", it.title).put("c", it.channel)
                .put("th", it.thumbnail ?: "").put("d", it.durationSec).put("m", it.music).put("l", it.live)
                // BUG-2 (E3): the channel link was dropped, so channel taps on history cards did nothing.
                .put("cu", it.channelUrl ?: "").put("ca", it.channelAvatar ?: ""))
        }
    }.toString()

    internal fun decode(raw: String?): List<YtItem> {
        if (raw.isNullOrBlank()) return emptyList()
        val a = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        // R16 (G5): one bad entry used to throw here, load() then showed an empty list and the
        // next add() saved that empty list over the whole history. Skip only the bad entry.
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            if (o.optString("id").isBlank()) return@mapNotNull null
            YtItem(
                id = o.getString("id"), url = o.optString("url"), title = o.optString("t"), channel = o.optString("c"),
                thumbnail = o.optString("th").ifBlank { null }, durationSec = o.optLong("d"), music = o.optBoolean("m"), live = o.optBoolean("l"),
                channelUrl = o.optString("cu").ifBlank { null }, channelAvatar = o.optString("ca").ifBlank { null },
            )
        }
    }
}
