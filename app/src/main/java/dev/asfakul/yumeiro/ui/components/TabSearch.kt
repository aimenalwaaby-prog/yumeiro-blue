/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One search entry point per tab: the magnifier in the top bar. Pages with their own search
 * (YouTube, YouTube Music) no longer pin a wide box to the top; the top bar asks them to open it
 * here, and they show the field (focused) only while it is wanted.
 */
object TabSearch {
    const val YT_VIDEO = "yt_video"
    const val YT_MUSIC = "yt_music"
    const val MUSIC_MIX = "music_mix"
    /** r34 item 7: the search of one extension's page on Yumix (its own box is gone from the page). */
    const val YUMIX_PICK = "yumix_pick"

    private val _open = MutableStateFlow<String?>(null)
    val open: StateFlow<String?> = _open.asStateFlow()

    fun toggle(key: String) { _open.value = if (_open.value == key) null else key }
    fun close(key: String) { if (_open.value == key) _open.value = null }
}
