/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Carried r32 item 22: swipe left / right in the manga and novel readers to move to the next / previous chapter.
 *
 * A sideways swipe (clearly more sideways than up / down, one finger) pulls a hint in from the edge: the chapter it
 * goes to, filling with the theme colour once letting go will turn. Up / down scrolling, taps, pinch and zoomed
 * panning stay with the reader. Over a page pager ([observeOnly]) the pager keeps every drag; the hint only appears
 * at its first / last page, where the pager cannot move, so the swipe goes on into the chapter before / after.
 */
object ChapterSwipe {
    /** The share of the width a swipe must travel to turn the chapter. */
    const val COMMIT_SHARE = 0.26f
    /** A quick flick turns it from this share on. */
    const val FLICK_SHARE = 0.08f
    const val FLICK_VELOCITY = 1_300f

    /** Pure: +1 next chapter, -1 previous, 0 none, from how far ([dx], px) and how fast ([vx], px/s) the finger went. */
    fun decide(dx: Float, vx: Float, width: Float, rtl: Boolean): Int {
        if (width <= 0f) return 0
        val far = abs(dx) >= width * COMMIT_SHARE
        val flick = abs(dx) >= width * FLICK_SHARE && abs(vx) >= FLICK_VELOCITY && (vx < 0) == (dx < 0)
        if (!far && !flick) return 0
        val forward = (dx < 0) != rtl
        return if (forward) 1 else -1
    }

    /** Pure: the swipe is sideways when it travelled [slop] and is clearly more across than along. */
    fun sideways(dx: Float, dy: Float, slop: Float): Boolean? {
        if (abs(dx) < slop && abs(dy) < slop) return null
        return abs(dx) > abs(dy) * 1.8f
    }
}

@Composable
fun ChapterSwipeBox(
    prevLabel: String?,
    nextLabel: String?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    rtl: Boolean = false,
    observeOnly: Boolean = false,
    canPrev: () -> Boolean = { true },
    canNext: () -> Boolean = { true },
    blocked: () -> Boolean = { false },
    content: @Composable BoxScope.() -> Unit,
) {
    val pull = remember { Animatable(0f) }
    val width = remember { mutableIntStateOf(0) }
    val armed = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val prev by rememberUpdatedState(prevLabel)
    val next by rememberUpdatedState(nextLabel)
    val goPrev by rememberUpdatedState(onPrev)
    val goNext by rememberUpdatedState(onNext)
    val canP by rememberUpdatedState(canPrev)
    val canN by rememberUpdatedState(canNext)
    val stop by rememberUpdatedState(blocked)
    Box(
        modifier.pointerInput(rtl, observeOnly) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                width.intValue = size.width
                if (stop()) return@awaitEachGesture
                val vt = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                var dx = 0f; var dy = 0f
                var mode: Boolean? = null // true sideways, false along
                var allowed = 0
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    if (ev.changes.count { it.pressed } > 1) { allowed = 0; break }
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    vt.addPosition(c.uptimeMillis, c.position)
                    val d = c.positionChange(); dx += d.x; dy += d.y
                    if (mode == null) {
                        mode = ChapterSwipe.sideways(dx, dy, viewConfiguration.touchSlop)
                        if (mode == true) {
                            val forward = (dx < 0) != rtl
                            allowed = if (forward) { if (next != null && canN()) 1 else 0 } else { if (prev != null && canP()) -1 else 0 }
                            if (allowed == 0) break
                        }
                        if (mode == false) break
                    }
                    if (mode == true && allowed != 0) {
                        // The finger may come back past where it started: the hint never flips side mid-swipe.
                        val toward = if ((allowed == 1) != rtl) minOf(dx, 0f) else maxOf(dx, 0f)
                        scope.launch { pull.snapTo(toward) }
                        val ready = ChapterSwipe.decide(toward, 0f, size.width.toFloat(), rtl) != 0
                        if (ready != (armed.floatValue > 0f)) {
                            armed.floatValue = if (ready) 1f else 0f
                            if (ready) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        if (!observeOnly) c.consume()
                    }
                }
                if (mode == true && allowed != 0) {
                    val v = vt.calculateVelocity()
                    val turn = ChapterSwipe.decide(pull.value, v.x, size.width.toFloat(), rtl)
                    armed.floatValue = 0f
                    scope.launch { pull.animateTo(0f, spring(stiffness = 700f)) }
                    if (turn == allowed) { if (turn > 0) goNext() else goPrev() }
                } else if (pull.value != 0f) scope.launch { pull.animateTo(0f, spring(stiffness = 700f)) }
            }
        },
    ) {
        content()
        val p = pull.value
        if (abs(p) > 1f && width.intValue > 0) {
            // Finger moving left brings the hint in from the right edge, and the other way round.
            val fromRight = p < 0
            val forward = fromRight != rtl
            val label = if (forward) next else prev
            val share = (abs(p) / (width.intValue * ChapterSwipe.COMMIT_SHARE)).coerceIn(0f, 1f)
            val ready = share >= 1f
            Box(Modifier.fillMaxSize(), contentAlignment = if (fromRight) Alignment.CenterEnd else Alignment.CenterStart) {
                Row(
                    Modifier
                        .graphicsLayer {
                            val travel = 96.dp.toPx()
                            translationX = (if (fromRight) 1f else -1f) * travel * (1f - share)
                            alpha = (0.35f + 0.65f * share)
                        }
                        .padding(horizontal = 12.dp)
                        .widthIn(max = 260.dp)
                        .background(if (ready) SpotifyGreen else androidx.compose.ui.graphics.Color(0xE6202020), yuRound(22))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("chapter_swipe_hint")
                        .semantics { contentDescription = label.orEmpty() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (ready) OnAccent else androidx.compose.ui.graphics.Color.White
                    // The arrow points the way the finger moves.
                    if (fromRight) Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = tint, modifier = Modifier.size(18.dp))
                    if (fromRight) Spacer(Modifier.width(8.dp))
                    Text(label.orEmpty(), color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (!fromRight) Spacer(Modifier.width(8.dp))
                    if (!fromRight) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = tint, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
