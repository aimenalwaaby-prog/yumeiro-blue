/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlin.math.abs

/**
 * r33 item 28: the one tab look and swipe-to-switch.
 *
 * [SegmentedTabs] — a glass track with the theme-colour pill sliding under the picked tab (spring, no motion when
 * the person asked for less). [Modifier.tabSwipe] — a clear sideways swipe on a tab's content moves to the next /
 * previous tab. It only watches: rows that scroll sideways, vertical lists, taps and long-presses keep their
 * gestures (a drag anything below consumed is ignored), and a mostly-vertical drag never switches.
 */
object TabSwipe {
    /** The share of the content width a swipe must travel. */
    const val COMMIT_SHARE = 0.22f
    const val FLICK_SHARE = 0.08f
    const val FLICK_VELOCITY = 1_200f

    /**
     * Pure: the tab to show after a drag of ([dx], [dy]) px at [vx] px/s over content [width] px wide, from [index]
     * of [count]; [index] itself when nothing changes (too short, too vertical, at the first / last tab).
     */
    fun target(index: Int, count: Int, dx: Float, dy: Float, vx: Float, width: Float, rtl: Boolean): Int {
        if (count < 2 || width <= 0f) return index
        if (abs(dx) < abs(dy) * 1.6f) return index
        val far = abs(dx) >= width * COMMIT_SHARE
        val flick = abs(dx) >= width * FLICK_SHARE && abs(vx) >= FLICK_VELOCITY && (vx < 0) == (dx < 0)
        if (!far && !flick) return index
        val forward = (dx < 0) != rtl
        return (if (forward) index + 1 else index - 1).coerceIn(0, count - 1)
    }
}

/** Swipe left / right on a tab's content to switch tabs (see [TabSwipe]). */
fun Modifier.tabSwipe(index: Int, count: Int, onSelect: (Int) -> Unit, enabled: Boolean = true): Modifier = composed {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pick by rememberUpdatedState(onSelect)
    val at by rememberUpdatedState(index)
    if (!enabled || count < 2) this else this.testTag("tab_swipe").pointerInput(count, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var dx = 0f; var dy = 0f
            var taken = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Final)
                if (ev.changes.size > 1) { taken = true }
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                // Something below (a sideways row, a pager, a slider, a vertical list) used this drag.
                if (c.isConsumed && c.pressed) taken = true
                if (!c.pressed) break
                dx = c.position.x - down.position.x
                dy = c.position.y - down.position.y
                tracker.addPosition(c.uptimeMillis, c.position)
            }
            if (!taken) {
                val next = TabSwipe.target(at, count, dx, dy, tracker.calculateVelocity().x, size.width.toFloat(), rtl)
                if (next != at) pick(next)
            }
        }
    }
}

/**
 * Fixed tabs (two to four): one glass track, the theme-colour pill slides to the picked tab. 44 dp tall (also the
 * tap size), D-pad reachable, TalkBack hears "Tab, selected".
 */
@Composable
fun SegmentedTabs(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit, tagFor: (Int) -> String,
    modifier: Modifier = Modifier, containerTag: String? = null,
) {
    val p = LocalMtPalette.current
    val reduced = reducedMotion()
    val shape = yuRound(22)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).clip(shape).background(dev.asfakul.yumeiro.ui.theme.AccentGlass.fill(p), shape) // r33 item 27: one accent glass
            .border(dev.asfakul.yumeiro.ui.theme.LiquidGlass.Rim, dev.asfakul.yumeiro.ui.theme.AccentGlass.rim(p), shape).padding(3.dp)
            .then(if (containerTag != null) Modifier.testTag(containerTag) else Modifier),
    ) {
        val n = labels.size.coerceAtLeast(1)
        val w = maxWidth / n
        val x by animateDpAsState(
            w * selected.coerceIn(0, n - 1),
            if (reduced) tween(0) else spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "seg_tab",
        )
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(yuRound(19)).background(p.accent))
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            labels.forEachIndexed { i, label ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(yuRound(19))
                        .clickable(role = Role.Tab, onClickLabel = label) { if (!on) onSelect(i) }
                        .semantics { this.selected = on }.testTag(tagFor(i)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (on) p.onAccent else p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
        }
    }
}
