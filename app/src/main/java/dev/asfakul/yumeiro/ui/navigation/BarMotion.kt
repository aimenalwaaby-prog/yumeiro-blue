/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import android.os.SystemClock

/**
 * r28 item 9: every bar item moves the same way. Main tabs are pages of the tab pager and slide side by side; pinned
 * shortcuts (Downloads, Settings, Manga...) are NavHost pages and used to arrive like a sub-page (push from the right
 * over Home, which only drifted a third of the way), whatever side of the bar they sat on. A bar tap now arms a
 * lateral move for that one navigation: both pages slide the full width, towards the side the item sits on in the
 * bar, with the pager's own length and curve.
 *
 * Armed per (from, to) route pair, so the next transition with another pair (a Back, a card tap) keeps the normal
 * push / pop. Expires after [WINDOW_MS] so an arm whose navigation never ran cannot leak into a later one.
 * The window is wall time from the tap; a low-RAM phone can spend well over a second composing a page it opens for
 * the first time before the transition asks for its direction (run 46189157979, api33-lowram: 900 ms was too short and
 * the first shortcut drifted like a sub-page), so it is generous: the (from, to) match is what keeps it precise.
 */
object BarMotion {
    const val WINDOW_MS = 4_000L

    private data class Arm(val from: String, val to: String, val dir: Int, val at: Long)
    @Volatile private var arm: Arm? = null

    /** Route identity without arguments: "sources?tab=x" and "sources?tab={tab}" are the same page. */
    fun key(route: String?): String = route.orEmpty().substringBefore('?').substringBefore("/{").substringBefore('/')

    /**
     * Pure: +1 when [to] sits right of [from] in the bar, -1 when left, 0 when either is not in the bar (or the same).
     * In right-to-left layouts the bar is mirrored, and so is the slide (the pager does the same).
     */
    fun direction(barRoutes: List<String>, from: String?, to: String, rtl: Boolean = false): Int {
        val a = barRoutes.indexOf(from ?: return 0)
        val b = barRoutes.indexOf(to)
        if (a < 0 || b < 0 || a == b) return 0
        val d = if (b > a) 1 else -1
        return if (rtl) -d else d
    }

    fun arm(fromRoute: String?, toRoute: String, dir: Int, now: Long = SystemClock.uptimeMillis()) {
        arm = if (dir == 0) null else Arm(key(fromRoute), key(toRoute), dir, now)
    }

    /** The armed direction for this transition, or 0 for the normal push / pop. */
    fun lateral(fromRoute: String?, toRoute: String?, now: Long = SystemClock.uptimeMillis()): Int {
        val a = arm ?: return 0
        if (now - a.at > WINDOW_MS) { arm = null; return 0 }
        return if (a.from == key(fromRoute) && a.to == key(toRoute)) a.dir else 0
    }

    fun clear() { arm = null }
}
