/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r31 corrections item 1: Settings → Navigation → Top navigation. The person picks which icons sit on
 * the right of the top bar, at most [MAX] at a time, from Search, Inbox, Yumeiro AI, Extensions and
 * Show videos. Show videos appears by itself where it applies (Yumix with an extension to pick) and can
 * be hidden like the others. Order on the bar is always the catalogue order, so the bar never jumps.
 *
 * The rules are pure (no Compose) and unit tested (GroupR31cTopNavTest).
 */
object TopNavPrefs {
    const val MAX = 3

    enum class Action(val id: String) {
        SEARCH("search"), INBOX("inbox"), ASSISTANT("assistant"), EXTENSIONS("extensions"), SHOW_VIDEOS("show_videos");
        companion object { fun of(id: String?): Action? = entries.firstOrNull { it.id == id } }
    }

    /** Search, Inbox and Show videos: the three the bar had before (the AI sparkle is no longer on every page). */
    val DEFAULT: List<Action> = listOf(Action.SEARCH, Action.INBOX, Action.SHOW_VIDEOS)

    private const val PREFS = "yu_top_nav"
    private const val KEY = "actions"
    private val _on = MutableStateFlow(DEFAULT)
    val on: StateFlow<List<Action>> = _on.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        _on.value = if (raw == null) DEFAULT else sanitize(raw.split(',').mapNotNull { Action.of(it) })
        loaded = true
    }

    /** Catalogue order, no repeats, at most [MAX]. */
    fun sanitize(list: List<Action>): List<Action> {
        val set = list.toSet()
        return Action.entries.filter { it in set }.take(MAX)
    }

    /** Result of a toggle: the new list, or null when a 4th icon was refused. */
    fun toggled(current: List<Action>, a: Action): List<Action>? = when {
        a in current -> current - a
        current.size >= MAX -> null
        else -> sanitize(current + a)
    }

    /** Applies a toggle and saves it; false when refused (already [MAX] on). */
    fun toggle(context: Context, a: Action): Boolean {
        val next = toggled(_on.value, a) ?: return false
        save(context, next)
        return true
    }

    fun reset(context: Context) = save(context, DEFAULT)

    private fun save(context: Context, list: List<Action>) {
        _on.value = sanitize(list)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, _on.value.joinToString(",") { it.id }).apply()
    }

    /**
     * What the bar shows on this page: the picked icons that apply here ([available]), catalogue order,
     * never more than [MAX].
     */
    fun shown(on: List<Action>, available: Set<Action>): List<Action> =
        sanitize(on).filter { it in available }

    /** Test hook: forget the loaded state. */
    internal fun resetForTest(list: List<Action> = DEFAULT) { _on.value = list; loaded = true }
}
