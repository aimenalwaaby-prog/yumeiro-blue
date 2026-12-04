/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.space

import android.content.Context
import dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r31 §5: the tools in Yumeiro Space, in the person's order. The catalogue is [Shortcut] (the same pages the bar
 * can link to, with the same icons and open action), so Space and the bar never disagree about what a tool is.
 */
object SpacePrefs {
    private const val PREFS = "yumeiro_space"
    private const val KEY = "tools"

    /** §5 defaults, in this order. */
    val DEFAULTS: List<Shortcut> = listOf(
        Shortcut.YUMIX, Shortcut.YTMUSIC, Shortcut.YOUTUBE, Shortcut.LIVE, Shortcut.DOWNLOADS,
        Shortcut.ASSISTANT, Shortcut.TELEGRAM, Shortcut.REDDIT, Shortcut.WEBSITES, Shortcut.MANGA,
        Shortcut.NOVELS, Shortcut.EXTENSIONS, Shortcut.SETTINGS, Shortcut.DEVICE_VIDEOS, Shortcut.AUDIO,
    )

    private val _tools = MutableStateFlow<List<Shortcut>?>(null)

    fun tools(context: Context): StateFlow<List<Shortcut>?> {
        if (_tools.value == null) _tools.value = load(context)
        return _tools.asStateFlow()
    }

    fun current(context: Context): List<Shortcut> = _tools.value ?: load(context).also { _tools.value = it }

    /** Tools that can still be added (every catalogue entry not in Space yet). */
    fun addable(context: Context): List<Shortcut> = current(context).let { now -> Shortcut.entries.filter { it !in now } }

    fun add(context: Context, s: Shortcut) { val now = current(context); if (s !in now) save(context, now + s) }

    fun remove(context: Context, s: Shortcut) = save(context, current(context) - s)

    /** Moves [s] by [delta] places (negative = earlier); out of range moves are ignored. */
    fun move(context: Context, s: Shortcut, delta: Int) {
        val now = current(context).toMutableList()
        val from = now.indexOf(s); val to = from + delta
        if (from < 0 || to !in now.indices) return
        now.removeAt(from); now.add(to, s)
        save(context, now)
    }

    fun reset(context: Context) = save(context, DEFAULTS)

    /** Tests only: forget the in-memory copy so the next read comes from storage (a fresh process). */
    internal fun forgetCache() { _tools.value = null }

    /** Stored ids to tools: unknown ids are dropped, repeats keep the first, nothing stored = defaults. */
    internal fun parse(raw: String?): List<Shortcut> {
        if (raw == null) return DEFAULTS
        return raw.split(',').mapNotNull { Shortcut.of(it.trim()) }.distinct()
    }

    private fun load(context: Context): List<Shortcut> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    private fun save(context: Context, list: List<Shortcut>) {
        val clean = list.distinct()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, clean.joinToString(",") { it.id }).apply()
        _tools.value = clean
    }
}
