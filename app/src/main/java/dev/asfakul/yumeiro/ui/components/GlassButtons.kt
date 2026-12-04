/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import dev.asfakul.yumeiro.ui.theme.AccentGlass
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/**
 * r33 item 27: every secondary (outlined) button in the app is the one accent glass: the theme colour as
 * see-through glass plus an accent rim. Same parameters as Material's OutlinedButton, so call sites read the
 * same; a caller's own content colour is kept, a caller's transparent container becomes the accent glass.
 */
@Composable
fun GlassOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val p = LocalMtPalette.current
    val fill = AccentGlass.fill(p)
    val glassColors = if (colors.containerColor.alpha < 0.01f) colors.copy(
        containerColor = fill,
        contentColor = if (colors.contentColor == ButtonDefaults.outlinedButtonColors().contentColor) p.textPrimary else colors.contentColor,
        disabledContainerColor = fill.copy(alpha = fill.alpha * 0.5f),
    ) else colors
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = glassColors,
        elevation = elevation,
        border = border ?: BorderStroke(dev.asfakul.yumeiro.ui.theme.LiquidGlass.Rim, if (enabled) AccentGlass.rim(p) else AccentGlass.rim(p).copy(alpha = 0.2f)),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

