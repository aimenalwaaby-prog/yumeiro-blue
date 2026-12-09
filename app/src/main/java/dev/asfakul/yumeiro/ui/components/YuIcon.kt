/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.theme.UiScale

/**
 * r43 (size audit vs AnymeX / Zangetsu, docs: AUDIT_r43_sizes.md): the app's one icon. Both benchmarks draw their
 * glyphs at 20 dp (AnymeX: 256 of its sized icons are 20, Zangetsu 67 of 156); Material's default is 24 dp, which
 * ~460 Yumeiro icons fell back to. Same signature as Material 3's Icon, so call sites only change their import.
 *
 * The default is appended after the caller's [Modifier], exactly where Material appends its 24 dp, so any size the
 * caller set (size, fillMaxSize, requiredSize…) still wins. Compact phones get [COMPACT]; standard size and Yumeiro TV
 * (ten-foot reading distance) keep [STANDARD].
 */
object YuIconDefaults {
    val COMPACT: Dp = 20.dp
    val STANDARD: Dp = 24.dp
    /** The default glyph for the current size setting. Pure. */
    fun size(compact: Boolean): Dp = if (compact) COMPACT else STANDARD
}

@Composable
fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = androidx.compose.material3.Icon(
    imageVector, contentDescription, modifier.size(YuIconDefaults.size(UiScale.compact)), tint,
)

/** Vector painters (painterResource of a vector drawable) take the app default; bitmaps keep their own size. */
@Composable
fun Icon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = androidx.compose.material3.Icon(
    painter, contentDescription,
    if (painter is VectorPainter) modifier.size(YuIconDefaults.size(UiScale.compact)) else modifier, tint,
)

@Composable
fun Icon(
    bitmap: androidx.compose.ui.graphics.ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = androidx.compose.material3.Icon(bitmap, contentDescription, modifier, tint)
