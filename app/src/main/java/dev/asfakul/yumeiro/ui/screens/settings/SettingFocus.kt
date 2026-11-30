/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.dp

/**
 * R28 item 17: the setting a search result pointed at. The page that holds it provides this; the row whose title
 * is [target] scrolls itself into view and glows twice (a still tint with Remove animations), so a person who
 * searched "Subtitle style" lands on that row, not just on its page.
 */
class SettingFocus(val target: String) {
    /** Set by the row once it is on screen (the page stops scrolling to look for it). */
    val found = mutableStateOf(false)
    fun matches(title: String): Boolean = title.equals(target, ignoreCase = true) || title.startsWith(target, ignoreCase = true)
}

val LocalSettingFocus = staticCompositionLocalOf<SettingFocus?> { null }

/** For tests and logs: the last row that was brought into view by a search (its title). */
object SettingFocusProbe { @Volatile var lastShown: String? = null }

/** Applied by the shared rows (toggle, action): does nothing unless this row is the one a search pointed at. */
@Composable
internal fun Modifier.settingFocus(title: String): Modifier {
    val f = LocalSettingFocus.current ?: return this
    if (!f.matches(title)) return this
    val requester = remember { BringIntoViewRequester() }
    val glow = remember { Animatable(0f) }
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val tint = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent
    LaunchedEffect(f) {
        f.found.value = true
        runCatching { requester.bringIntoView() }
        // The page may still be sliding in or laying out its list (run 46192182028: the row was composed but left
        // below the fold on api36). Ask again once the page has settled.
        kotlinx.coroutines.delay(if (reduced) 120 else 420)
        runCatching { requester.bringIntoView() }
        SettingFocusProbe.lastShown = title
        if (reduced) {
            glow.snapTo(0.8f); kotlinx.coroutines.delay(1_200); glow.snapTo(0f)
        } else repeat(2) {
            glow.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
            glow.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
        }
    }
    return this.bringIntoViewRequester(requester).drawBehind {
        val a = glow.value
        if (a > 0f) drawRoundRect(tint.copy(alpha = 0.22f * a), cornerRadius = CornerRadius(12.dp.toPx()))
    }
}
