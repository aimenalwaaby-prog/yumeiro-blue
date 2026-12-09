/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube.music

import android.content.Context
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r44 music: the speed dial at the top of YouTube Music Home. A grid of songs one tap away: the songs the
 * user pinned (newest pin first), then filled from what they listen to and from Quick picks, up to [SIZE].
 * Pins belong to the profile (like the listening history) and are kept on the phone.
 */
object SpeedDial {
    const val SIZE = 9
    private const val PREFS = "ym_speed_dial"
    private const val KEY = "pinned_v1"

    private val _pinned = MutableStateFlow<List<YtItem>>(emptyList())
    val pinned: StateFlow<List<YtItem>> = _pinned.asStateFlow()
    @Volatile private var loadedFor: String? = null

    private fun prefs(context: Context) = context.getSharedPreferences(
        dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE,
    )

    /** Reads the pins of the current profile (again after a profile switch). */
    fun load(context: Context): List<YtItem> {
        val profile = dev.asfakul.yumeiro.profiles.Profiles.currentFlow.value
        if (loadedFor == profile) return _pinned.value
        _pinned.value = runCatching { YtHistory.decode(prefs(context).getString(KEY, null)) }.getOrDefault(emptyList())
        loadedFor = profile
        return _pinned.value
    }

    fun isPinned(id: String): Boolean = _pinned.value.any { it.id == id }

    /** Pins [item] (it goes first) or, when already pinned, unpins it. Returns true when it is pinned now. */
    fun toggle(context: Context, item: YtItem): Boolean {
        load(context)
        val now = _pinned.value
        val next = if (now.any { it.id == item.id }) now.filterNot { it.id == item.id }
        else (listOf(item.copy(music = true)) + now).take(SIZE)
        _pinned.value = next
        prefs(context).edit().putString(KEY, YtHistory.encode(next)).apply()
        return next.any { it.id == item.id }
    }

    /** The tiles: pinned first, then [history], then [picks]; each song once, at most [SIZE]. */
    fun tiles(pinned: List<YtItem>, history: List<YtItem>, picks: List<YtItem>): List<YtItem> =
        (pinned + history + picks).distinctBy { it.id }.take(SIZE)
}
