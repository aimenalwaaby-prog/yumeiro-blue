/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** One shape of a Hugeicons glyph: path data, stroked, filled in the source, closed, line width. */
internal class P(val d: String, val stroke: Boolean, val fill: Boolean, val closed: Boolean, val width: Float)

/** Soft fill under the line in the active (duo) form. Tinted by Icon, so it follows the palette. */
internal const val DUO_FILL_ALPHA = 0.32f

/**
 * Builds a 24-unit glyph. The line form draws the source as is. The duo form adds a soft fill of
 * every closed shape under the same line, the active-tab look (filled, details still readable).
 */
internal fun build(name: String, parts: List<P>, duo: Boolean): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        parts.forEach { p ->
            val nodes = PathParser().parsePathString(p.d).toNodes()
            if (duo && p.closed && !p.fill) addPath(
                pathData = nodes, pathFillType = PathFillType.NonZero,
                fill = SolidColor(Color.Black), fillAlpha = DUO_FILL_ALPHA,
            )
            addPath(
                pathData = nodes,
                pathFillType = PathFillType.NonZero,
                fill = if (p.fill) SolidColor(Color.Black) else null,
                stroke = if (p.stroke) SolidColor(Color.Black) else null,
                strokeLineWidth = if (p.stroke) (if (duo) p.width + 0.3f else p.width) else 0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
