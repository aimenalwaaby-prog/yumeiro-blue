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
 * r34 item 34: like the bottom bar, any page it can pin ([NavPrefs.Shortcut]: Downloads, History, Sports…) can sit
 * up here too, after the actions, in the order added; up to [MAX] icons in all (was 3).
 *
 * The rules are pure (no Compose) and unit tested (GroupR31cTopNavTest, r34/TopNavMoreTest).
 */
object TopNavPrefs {
    const val MAX = 4
    private const val PAGE_PREFIX = "page:"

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
    private val _pages = MutableStateFlow<List<NavPrefs.Shortcut>>(emptyList())
    /** r34 item 34: pages on the top bar (after the actions), in the order they were added. */
    val pages: StateFlow<List<NavPrefs.Shortcut>> = _pages.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        val parts = raw?.split(',').orEmpty()
        _on.value = if (raw == null) DEFAULT else sanitize(parts.mapNotNull { Action.of(it) })
        _pages.value = sanitizePages(parts.filter { it.startsWith(PAGE_PREFIX) }.mapNotNull { NavPrefs.Shortcut.of(it.removePrefix(PAGE_PREFIX)) }, _on.value.size)
        loaded = true
    }

    /**
     * Pages offered for the top bar: what the bottom bar offers, less the ones an action already covers (Inbox,
     * Extensions, Yumeiro AI).
     */
    fun offeredPages(): List<NavPrefs.Shortcut> = NavPrefs.Shortcut.offered().filter { it !in ACTION_PAGES }
    private val ACTION_PAGES = setOf(NavPrefs.Shortcut.INBOX, NavPrefs.Shortcut.EXTENSIONS, NavPrefs.Shortcut.ASSISTANT)

    /** No repeats, no page an action covers, room left after [actions] icons. */
    fun sanitizePages(list: List<NavPrefs.Shortcut>, actions: Int): List<NavPrefs.Shortcut> =
        list.distinct().filter { it !in ACTION_PAGES }.take((MAX - actions).coerceAtLeast(0))

    /** Result of a page toggle: the new page list, or null when the bar is full. */
    fun toggledPage(actions: List<Action>, pages: List<NavPrefs.Shortcut>, s: NavPrefs.Shortcut): List<NavPrefs.Shortcut>? = when {
        s in pages -> pages - s
        s in ACTION_PAGES || actions.size + pages.size >= MAX -> null
        else -> pages + s
    }

    /** Adds or removes page [s]; false when refused (the bar already holds [MAX] icons). */
    fun togglePage(context: Context, s: NavPrefs.Shortcut): Boolean {
        val next = toggledPage(_on.value, _pages.value, s) ?: return false
        save(context, _on.value, next)
        return true
    }

    /** Catalogue order, no repeats, at most [MAX]. */
    fun sanitize(list: List<Action>): List<Action> {
        val set = list.toSet()
        return Action.entries.filter { it in set }.take(MAX)
    }

    /** Result of a toggle: the new list, or null when the bar is full ([pages] pages count too). */
    fun toggled(current: List<Action>, a: Action, pages: Int = 0): List<Action>? = when {
        a in current -> current - a
        current.size + pages >= MAX -> null
        else -> sanitize(current + a)
    }

    /** Applies a toggle and saves it; false when refused (already [MAX] on). */
    fun toggle(context: Context, a: Action): Boolean {
        val next = toggled(_on.value, a, _pages.value.size) ?: return false
        save(context, next, _pages.value)
        return true
    }

    fun reset(context: Context) = save(context, DEFAULT, emptyList())

    private fun save(context: Context, list: List<Action>, pages: List<NavPrefs.Shortcut>) {
        _on.value = sanitize(list)
        _pages.value = sanitizePages(pages, _on.value.size)
        val raw = (_on.value.map { it.id } + _pages.value.map { PAGE_PREFIX + it.id }).joinToString(",")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, raw).apply()
    }

    /**
     * What the bar shows on this page: the picked icons that apply here ([available]), catalogue order,
     * never more than [MAX].
     */
    fun shown(on: List<Action>, available: Set<Action>): List<Action> =
        sanitize(on).filter { it in available }

    /** Test hook: forget the loaded state. */
    internal fun resetForTest(list: List<Action> = DEFAULT, pages: List<NavPrefs.Shortcut> = emptyList()) { _on.value = list; _pages.value = pages; loaded = true }
}
