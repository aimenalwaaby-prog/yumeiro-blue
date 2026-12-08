/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * R28 item 30: the one look for navigation and tool buttons, taken from Home › Spaces. A squircle in the
 * button's own hue (light → hue → deep), a soft top sheen, a white glyph, an optional kanji faintly stamped
 * behind and an optional badge. A press sinks it a little (spring; none with reduced motion). The scale runs
 * in the graphics layer only, so a press never re-lays out the grid.
 * Used by Home › Spaces, Library shortcuts and Live TV › Tools so they read as one family.
 */
@Composable
fun SpaceSeal(
    icon: ImageVector,
    hue: Color,
    interaction: InteractionSource,
    modifier: Modifier = Modifier,
    size: Dp = 58.dp,
    kanji: String? = null,
    badge: String? = null,
    busy: Boolean = false,
) {
    val p = LocalMtPalette.current
    val pressed by interaction.collectIsPressedAsState()
    val reduced = reducedMotion()
    val scale by animateFloatAsState(
        if (pressed && !reduced) 0.92f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 600f), label = "seal",
    )
    val seal = yuRound((size.value * 0.345f).toInt())
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (p.isDark) 10.dp else 6.dp, seal, ambientColor = hue, spotColor = hue)
            .clip(seal)
            .background(Brush.linearGradient(listOf(lerp(hue, Color.White, 0.18f), hue, lerp(hue, Color.Black, 0.28f)))),
        contentAlignment = Alignment.Center,
    ) {
        if (kanji != null) Text(
            kanji, color = Color.White.copy(alpha = 0.20f), fontSize = (size.value * 0.59f).sp, lineHeight = (size.value * 0.59f).sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 8.dp).clearAndSetSemantics { testTag = "seal_kanji" },
        )
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.45f to Color.Transparent)))
        if (busy) CircularProgressIndicator(Modifier.size(size * 0.4f), color = Color.White, strokeWidth = 2.5.dp)
        else Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.45f))
        if (badge != null) Text(
            badge, color = hue, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 5.dp),
        )
    }
}
