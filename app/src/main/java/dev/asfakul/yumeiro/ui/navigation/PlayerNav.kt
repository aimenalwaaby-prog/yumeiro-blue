/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Item 50: a tap on the playing notification brings that player back (full screen), not only the app. The media
 * notifications' intents carry [ACTION_VIDEO] / [ACTION_MUSIC]; MainActivity calls [open] and the app shell, which
 * owns the player's minimized state, collects [requests] and clears it with [consumed].
 */
object PlayerNav {
    const val ACTION_VIDEO = "dev.asfakul.yumeiro.OPEN_VIDEO_PLAYER"
    const val ACTION_MUSIC = "dev.asfakul.yumeiro.OPEN_NOW_PLAYING"

    enum class Kind { VIDEO, MUSIC }

    private val _requests = MutableStateFlow<Kind?>(null)
    val requests: StateFlow<Kind?> = _requests.asStateFlow()

    fun open(kind: Kind) { _requests.value = kind }
    fun consumed() { _requests.value = null }

    fun kindOf(action: String?): Kind? = when (action) { ACTION_VIDEO -> Kind.VIDEO; ACTION_MUSIC -> Kind.MUSIC; else -> null }
}
