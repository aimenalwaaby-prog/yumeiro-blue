/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** R28 item 23: the person's subreddits and how feeds and clips behave. Stored on the device only. */
object RedditPrefs {
    private const val FILE = "reddit_prefs"
    val DEFAULT_SUBS = listOf("anime", "AnimeClips", "manga", "movies")

    data class Settings(
        /** Sort a feed opens with. */
        val sort: RedditFeed.Sort = RedditFeed.Sort.HOT,
        /** Period for Top. */
        val range: RedditFeed.Range = RedditFeed.Range.WEEK,
        /** Moderator-pinned posts at the top of the feed. */
        val showPinned: Boolean = true,
        /** Only posts with a clip, picture or gallery. */
        val mediaOnly: Boolean = false,
        /** Clips: false = the clip's adaptive stream (sound and picture on one clock), true = the file + its audio file. */
        val directFile: Boolean = false,
        /** Older posts load by themselves near the end of the list; off = a button. */
        val autoLoad: Boolean = true,
        /** Spoiler (and 18+) previews are blurred until tapped. */
        val blurSpoilers: Boolean = true,
    )

    private val _subs = MutableStateFlow(DEFAULT_SUBS)
    val subs: StateFlow<List<String>> = _subs.asStateFlow()
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()
    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        _subs.value = sp.getString("subs", null)?.split(',')?.mapNotNull { RedditFeed.nameOf(it) }?.distinctBy { it.lowercase() } ?: DEFAULT_SUBS
        _settings.value = Settings(
            sort = runCatching { RedditFeed.Sort.valueOf(sp.getString("sort", "HOT")!!) }.getOrDefault(RedditFeed.Sort.HOT),
            range = runCatching { RedditFeed.Range.valueOf(sp.getString("range", "WEEK")!!) }.getOrDefault(RedditFeed.Range.WEEK),
            showPinned = sp.getBoolean("pinned", true), mediaOnly = sp.getBoolean("media_only", false),
            directFile = sp.getBoolean("direct", false), autoLoad = sp.getBoolean("auto_load", true),
            blurSpoilers = sp.getBoolean("blur", true),
        )
        loaded = true
    }

    fun update(context: Context, s: Settings) {
        _settings.value = s
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("sort", s.sort.name).putString("range", s.range.name).putBoolean("pinned", s.showPinned)
            .putBoolean("media_only", s.mediaOnly).putBoolean("direct", s.directFile).putBoolean("auto_load", s.autoLoad)
            .putBoolean("blur", s.blurSpoilers).apply()
    }

    /** Adds a subreddit (any form [RedditFeed.nameOf] reads); returns its name, or null when it isn't one. */
    fun add(context: Context, input: String): String? {
        val n = RedditFeed.nameOf(input) ?: return null
        if (_subs.value.none { it.equals(n, true) }) saveSubs(context, _subs.value + n)
        return _subs.value.first { it.equals(n, true) }
    }

    fun remove(context: Context, name: String) = saveSubs(context, _subs.value.filterNot { it.equals(name, true) })

    private fun saveSubs(context: Context, list: List<String>) {
        _subs.value = list
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("subs", list.joinToString(",")).apply()
    }

    /** Tests start clean. */
    fun reset(context: Context) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
        loaded = false; load(context)
    }
}
