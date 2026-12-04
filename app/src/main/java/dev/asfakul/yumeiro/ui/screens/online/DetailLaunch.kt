/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.onFocusedBoundsChanged
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import dev.asfakul.yumeiro.ui.components.YuMotion
import dev.asfakul.yumeiro.ui.components.reducedMotion

/**
 * r33 item 31: Stream Details opens out of the card that was tapped in Yumix. Yumix remembers where the finger went
 * down ([recordLaunchPoint]); when a title opens within [FRESH_MS] of that touch the page grows from that point
 * ([open]) while Yumix settles back a little underneath ([underExit]); Back folds the page into the same point
 * ([close]). The hero then lands in three beats ([introProgress]): backdrop settles, poster rises, title follows.
 * Any other way in (search, notification, a row page) keeps the normal push.
 */
object DetailLaunch {
    const val OPEN_MS = 440
    const val CLOSE_MS = 380
    const val INTRO_MS = 720L
    const val FRESH_MS = 1_500L
    const val START_SCALE = 0.22f
    const val UNDER_SCALE = 0.94f

    private var down: Offset? = null
    private var downAt = 0L
    private var root = IntSize.Zero
    private var openedAt = 0L

    /** The point the open detail page grew from (kept for the close); null = it opened the normal way. */
    @Volatile var origin: TransformOrigin? = null
        private set

    fun noteDown(position: Offset, rootSize: IntSize, now: Long) { down = position; root = rootSize; downAt = now }

    /** A touch point as a transform origin of the window (0..1 both ways). Pure. */
    fun originOf(position: Offset, rootSize: IntSize): TransformOrigin =
        if (rootSize.width <= 0 || rootSize.height <= 0) TransformOrigin.Center
        else TransformOrigin((position.x / rootSize.width).coerceIn(0f, 1f), (position.y / rootSize.height).coerceIn(0f, 1f))

    /** Called when Yumix opens a title: the page will grow from the last touch if it is fresh. */
    fun arm(now: Long) {
        val p = down
        origin = if (p != null && now - downAt in 0..FRESH_MS) originOf(p, root) else null
        openedAt = if (origin != null) now else 0L
        down = null
    }

    /** Called once the page has folded away (or another page opened): the next open starts clean. */
    fun clear() { origin = null; openedAt = 0L }

    /** Where the hero intro is, 0 (just opened) .. 1 (landed); 1 when the page did not open from a card. Pure. */
    fun introProgress(now: Long, opened: Long = openedAt): Float =
        if (opened <= 0L) 1f else ((now - opened).toFloat() / INTRO_MS).coerceIn(0f, 1f)

    /** The three beats of the hero: each starts a little after the one before. Pure. */
    fun beat(progress: Float, index: Int): Float {
        val start = index * 0.18f
        return ((progress - start) / (1f - start)).coerceIn(0f, 1f)
    }

    fun open(reduced: Boolean, from: TransformOrigin): EnterTransition =
        if (reduced) fadeIn(tween(150))
        else scaleIn(tween(OPEN_MS, easing = YuMotion.Emphasized), initialScale = START_SCALE, transformOrigin = from) +
            fadeIn(tween(OPEN_MS / 2, easing = YuMotion.Standard))

    fun underExit(reduced: Boolean): ExitTransition =
        if (reduced) fadeOut(tween(150))
        else scaleOut(tween(OPEN_MS, easing = YuMotion.Emphasized), targetScale = UNDER_SCALE)

    fun close(reduced: Boolean, to: TransformOrigin): ExitTransition =
        if (reduced) fadeOut(tween(150))
        else scaleOut(tween(CLOSE_MS, easing = YuMotion.Emphasized), targetScale = START_SCALE, transformOrigin = to) +
            fadeOut(tween(CLOSE_MS / 2, delayMillis = CLOSE_MS / 2, easing = YuMotion.Standard))

    fun underEnter(reduced: Boolean): EnterTransition =
        if (reduced) fadeIn(tween(150))
        else scaleIn(tween(CLOSE_MS, easing = YuMotion.Emphasized), initialScale = UNDER_SCALE)
}

private val launchKeys = setOf(androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter, androidx.compose.ui.input.key.Key.NumPadEnter)

/** Yumix: remember where each touch went down (does not consume it, children keep their gestures). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.recordLaunchPoint(): Modifier = composed {
    val box = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // TV / keyboard: OK on a focused card opens from that card (its centre), like a touch does on the phone.
    val focusedCard = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onFocusedBoundsChanged { focusedCard[0] = it }
        .onPreviewKeyEvent { e ->
            if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key in launchKeys) {
                val c = focusedCard[0]?.takeIf { it.isAttached }
                if (c != null) {
                    val rootSize = generateSequence(c) { it.parentLayoutCoordinates }.last().size
                    val r = c.boundsInRoot()
                    DetailLaunch.noteDown(r.center, rootSize, android.os.SystemClock.uptimeMillis())
                }
            }
            false
        }
        .onGloballyPositioned { box[0] = it }.pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val c = box[0] ?: return@awaitEachGesture
            val rootSize = generateSequence(c) { it.parentLayoutCoordinates }.last().size
            DetailLaunch.noteDown(c.positionInRoot() + d.position, rootSize, android.os.SystemClock.uptimeMillis())
        }
    }
}

/** The hero intro progress for this page (0..1), continuing where it was if the page re-composes mid-intro. */
@Composable
internal fun rememberDetailIntro(): () -> Float {
    val reduced = reducedMotion()
    val start = remember { if (reduced) 1f else DetailLaunch.introProgress(android.os.SystemClock.uptimeMillis()) }
    val anim = remember { Animatable(start) }
    LaunchedEffect(Unit) {
        if (anim.value < 1f) anim.animateTo(1f, tween(((1f - anim.value) * DetailLaunch.INTRO_MS).toInt(), easing = YuMotion.Emphasized))
    }
    return { anim.value }
}
