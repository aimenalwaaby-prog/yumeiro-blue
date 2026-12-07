/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/**
 * r37 item 27: as many columns as fit [minSize] wide, but never fewer than [minCount]. `GridCells.Adaptive(168.dp)`
 * gave one column on a 360 dp phone (328 dp after padding) and on any phone with a larger display size, so
 * Telegram chats showed one huge video per row. Columns share the width equally (the last pixels go to the first ones).
 */
class AtLeastColumns(private val minSize: Dp, private val minCount: Int = 2) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> =
        sizes(availableSize, spacing, minSize.roundToPx(), minCount)

    override fun equals(other: Any?): Boolean = other is AtLeastColumns && other.minSize == minSize && other.minCount == minCount
    override fun hashCode(): Int = minSize.hashCode() * 31 + minCount

    companion object {
        /** Pure → unit tested: the column widths for [available] px. */
        fun sizes(available: Int, spacing: Int, minPx: Int, minCount: Int): List<Int> {
            val fit = if (minPx + spacing <= 0) minCount else (available + spacing) / (minPx + spacing)
            val count = maxOf(minCount, fit, 1)
            val usable = (available - spacing * (count - 1)).coerceAtLeast(0)
            val base = usable / count
            val extra = usable % count
            return List(count) { i -> base + if (i < extra) 1 else 0 }
        }
    }
}
