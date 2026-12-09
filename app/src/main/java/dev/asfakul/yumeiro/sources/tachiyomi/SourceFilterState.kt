/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import eu.kanade.tachiyomi.source.model.Filter

/**
 * r44 (message 17, manga 2a): a source's filter list is rebuilt by the source each time it is asked for, so the
 * choice made on the filter sheet is carried over by position (same kind and name) onto a fresh list.
 */
object SourceFilterState {
    /** Puts the states of [from] onto [to] where the filters match (same position, kind and name). */
    @Suppress("UNCHECKED_CAST")
    fun copy(from: List<Filter<*>>, to: List<Filter<*>>) {
        for (i in 0 until minOf(from.size, to.size)) {
            val a = from[i]; val b = to[i]
            if (a.javaClass != b.javaClass || a.name != b.name) continue
            when (a) {
                is Filter.Header, is Filter.Separator -> Unit
                is Filter.Group<*> -> copy(a.state.filterIsInstance<Filter<*>>(), (b as Filter.Group<*>).state.filterIsInstance<Filter<*>>())
                else -> runCatching { (b as Filter<Any?>).state = a.state }
            }
        }
    }

    /** How many filters in [list] differ from [defaults] (inside groups each changed item counts once). */
    fun changed(defaults: List<Filter<*>>, list: List<Filter<*>>): Int {
        var n = 0
        for (i in 0 until minOf(defaults.size, list.size)) {
            val d = defaults[i]; val f = list[i]
            if (d.javaClass != f.javaClass) continue
            n += when (f) {
                is Filter.Header, is Filter.Separator -> 0
                is Filter.Group<*> -> changed((d as Filter.Group<*>).state.filterIsInstance<Filter<*>>(), f.state.filterIsInstance<Filter<*>>())
                else -> if (d.state != f.state) 1 else 0
            }
        }
        return n
    }
}
