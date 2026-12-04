/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * r32 item 18: the chrome every bar page shares with Yumix. The top nav slides away as soon as the
 * page scrolls down and comes back only at the very top (the corrections item 1 rule), and the page
 * runs under the see-through dock, so its lists pad their last row by [LocalDockInset].
 */
object PageChrome {
    /** The top nav is away (any bar page other than the Yumix feed, which keeps its own state). */
    val hidden = MutableStateFlow(false)

    /**
     * The rule, on one scroll step seen from the page: [consumedY] is what the page's list moved
     * (negative = the content went up, i.e. the user scrolled down), [leftY] what it could not take
     * (positive = pulled past the top).
     */
    fun nextHidden(consumedY: Float, leftY: Float, travelled: Float, wasHidden: Boolean): Boolean = when {
        leftY > 0f -> false
        // Back where the page started (a pull-to-refresh inside the page may take the leftover).
        consumedY > 0f && travelled >= -0.5f -> false
        consumedY < 0f -> true
        else -> wasHidden
    }

    /** How far the page's content moved up since its top (px, 0 or negative), from the scroll steps seen. */
    private var travelled = 0f

    fun reset() { hidden.value = false; travelled = 0f }

    /** Watches every list inside the page (nested scroll), so a page needs no code of its own. */
    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            travelled = if (available.y > 0f) 0f else minOf(0f, travelled + consumed.y)
            val next = nextHidden(consumed.y, available.y, travelled, hidden.value)
            if (next != hidden.value) hidden.value = next
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            // A fling that ran into the top brings the nav back.
            if (available.y > 0f) { travelled = 0f; if (hidden.value) hidden.value = false }
            return Velocity.Zero
        }
    }
}

/** The height of the dock standing over the page (0 when there is none); lists add it below their last row. */
val LocalDockInset = compositionLocalOf { 0.dp }

/** [base] with its bottom raised by [dockBottom]: the last row scrolls clear of the see-through dock. */
@Composable
fun dockPadding(base: PaddingValues): PaddingValues {
    val dir = LocalLayoutDirection.current
    return PaddingValues(
        start = base.calculateStartPadding(dir),
        top = base.calculateTopPadding(),
        end = base.calculateEndPadding(dir),
        bottom = dockBottom(base.calculateBottomPadding()),
    )
}

/** A list's bottom padding: at least [min], and always clear of the dock with a small gap. */
@Composable
fun dockBottom(min: Dp): Dp = maxOf(min, LocalDockInset.current + 16.dp)
