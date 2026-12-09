/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * r46 (TV sweep 48168057695 / 48180519333): with the full player open, D-pad focus could sit on the page behind it
 * (Yumix's buttons), so Down walked through Yumix under the video. The player asks for focus when it opens, but the
 * page behind can take it back (window focus restore, a page that loads late). This guard sits at the app root:
 * while the full player is open and focus is not inside it, the first remote key is held back (down and up) and the
 * player takes focus instead. Sheets open in their own window, so their keys never pass here.
 */
object PlayerFocusGuard {
    /** The full (not minimized) player is open on a remote / keyboard device. */
    val open = mutableStateOf(false)
    /** Focus is somewhere inside the player. */
    val inside = mutableStateOf(false)
    /** Bumped when the player must take focus. */
    val ask = mutableIntStateOf(0)
    private var swallowUp = -1

    /** Pure: hold back this key and pull focus into the player? */
    fun shouldPull(open: Boolean, inside: Boolean, navKey: Boolean): Boolean = open && !inside && navKey

    /** Root key hook. [down] = key down; [code] = native key code; [navKey] = D-pad / OK / Enter. True = consumed. */
    fun onKey(down: Boolean, code: Int, navKey: Boolean): Boolean {
        if (!down) {
            if (code == swallowUp) { swallowUp = -1; return true }
            return false
        }
        if (!shouldPull(open.value, inside.value, navKey)) return false
        swallowUp = code
        ask.intValue++
        runCatching { android.util.Log.i("YuTvFocus", "player open, focus outside it: key $code pulls focus into the player") }
        return true
    }
}
