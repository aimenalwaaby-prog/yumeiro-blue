/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.findRootCoordinates

/**
 * B2 (Group B): feed cards rise in once, in a short stagger, the first time they appear.
 *
 * - No index plumbing: cards that first compose within [BURST_MS] of each other form one burst and
 *   each one waits [STEP_MS] more than the one before (at most [MAX_STEPS] steps), so a row that
 *   loads at once ripples in left to right, and a single late card just fades in.
 * - Once per card per process: scrolling back, returning to a tab or a recomposition never
 *   replays it ([firstTime] remembers the last [MEMORY] keys).
 * - Draw-phase only (alpha + translation in a graphics layer): no relayout, nothing for the GPU
 *   beyond one layer, so it stays inside a 16 ms frame on weak phones.
 * - Off with reduced motion and on low-RAM devices (cards simply appear).
 * - R28 item 49 (owner: "both-sides stagger"): where a card sits decides where it comes from. In the left third of
 *   the screen it slides in from the left, in the right third from the right, in the middle it rises ([side]). Read
 *   from the card's first placement, so a grid row splits outwards-in and a carousel's edge cards come from their edge.
 */
object Entrance {
    const val BURST_MS = 120L
    const val STEP_MS = 35
    const val MAX_STEPS = 8
    const val DURATION_MS = 320
    const val RISE_DP = 12
    const val SLIDE_DP = 28

    /** R28-49: -1 = from the left, 0 = rises, 1 = from the right, by the card's centre [centerX] on a [width] screen. */
    fun side(centerX: Float, width: Float): Int = when {
        width <= 0f -> 0
        centerX < width / 3f -> -1
        centerX > width * 2f / 3f -> 1
        else -> 0
    }
    private const val MEMORY = 4000

    private val seen = object : LinkedHashMap<Any, Unit>(256, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Unit>?) = size > MEMORY
    }
    private var burstAt = Long.MIN_VALUE
    private var burstCount = 0

    /** True the first time [key] is shown in this process. */
    @Synchronized fun firstTime(key: Any): Boolean = seen.put(key, Unit) == null

    /** Delay for a card that first composes at [nowMs]. */
    @Synchronized fun nextDelay(nowMs: Long): Int {
        if (burstAt == Long.MIN_VALUE || nowMs - burstAt > BURST_MS) { burstAt = nowMs; burstCount = 0 }
        val d = minOf(burstCount, MAX_STEPS) * STEP_MS
        burstCount++
        return d
    }

    @Synchronized fun resetForTest() { seen.clear(); burstAt = Long.MIN_VALUE; burstCount = 0; quietUntil = 0L }

    /**
     * B3 (Beta chapter): while a page slides in (push, pop, tab jump) its cards must not run their own
     * fade/rise on top of the page motion: that was one graphics layer and one animation per card in
     * the frames that already draw two pages. Navigation calls [quiet]; cards first shown inside the
     * window simply appear with their page (and count as seen).
     */
    @Volatile var quietUntil = 0L
        private set
    fun quiet(ms: Long = QUIET_MS, now: Long = android.os.SystemClock.uptimeMillis()) { quietUntil = maxOf(quietUntil, now + ms) }
    fun isQuiet(now: Long): Boolean = now < quietUntil
    const val QUIET_MS = 520L

    /** Cached once per process (it was a system-service call per card). */
    @Volatile private var lowRamCached: Boolean? = null
    fun lowRam(context: android.content.Context): Boolean = lowRamCached ?: runCatching {
        (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
    }.getOrDefault(false).also { lowRamCached = it }

    fun enabled(reduced: Boolean, lowRam: Boolean): Boolean = !reduced && !lowRam
    fun enabled(reduced: Boolean, lowRam: Boolean, now: Long): Boolean = enabled(reduced, lowRam) && !isQuiet(now)
}

/** See [Entrance]. [key] must be stable for the card (its item key). */
fun Modifier.yuEntrance(key: Any): Modifier = composed {
    val reduced = reducedMotion()
    val context = LocalContext.current
    val play = remember(key) { Entrance.firstTime(key) && Entrance.enabled(reduced, Entrance.lowRam(context), android.os.SystemClock.uptimeMillis()) }
    if (!play) return@composed Modifier
    val delayMs = remember(key) { Entrance.nextDelay(android.os.SystemClock.uptimeMillis()) }
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { t.animateTo(1f, tween(Entrance.DURATION_MS, delayMs, YuMotion.EmphasizedDecelerate)) }
    // R28-49: set at the first placement (before the first frame is drawn); a plain holder, no recomposition.
    val side = remember(key) { intArrayOf(Int.MIN_VALUE) }
    Modifier.onPlaced { c ->
        if (side[0] == Int.MIN_VALUE) {
            val root = c.findRootCoordinates().size.width.toFloat()
            side[0] = Entrance.side(c.positionInRoot().x + c.size.width / 2f, root)
        }
    }.graphicsLayer {
        val v = t.value
        val from = side[0].takeIf { it != Int.MIN_VALUE } ?: 0
        alpha = v
        translationX = (1f - v) * from * Entrance.SLIDE_DP.dp.toPx()
        translationY = if (from == 0) (1f - v) * Entrance.RISE_DP.dp.toPx() else 0f
    }
}

/** B2: a pressed card dips to 97 % with a soft spring; off with reduced motion. */
fun Modifier.yuPressScale(interaction: InteractionSource, pressed: Float = 0.97f): Modifier = composed {
    val reduced = reducedMotion()
    val down by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(
        if (down && !reduced) pressed else 1f,
        if (reduced) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.6f, stiffness = 700f),
        label = "yuPress",
    )
    Modifier.graphicsLayer { scaleX = s; scaleY = s }
}
