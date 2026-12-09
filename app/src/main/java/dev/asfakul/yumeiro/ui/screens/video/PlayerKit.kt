package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import androidx.compose.runtime.ReadOnlyComposable

/**
 * r42: one button language for the full-screen player, measured from AnymeX's player (MIT, studied, not copied):
 * its ControlButton comes in three sizes. Compact is a 36 dp tile with a 20 dp icon and 12 dp corners (action row,
 * top-bar tools). Normal is 44 / 24 / 16 (previous, next, seek). Primary is 48 / 26 / 18 (Back). Every tile has a faint
 * fill and a 0.5 dp rim, and an active tile shows only by its tint (no dot under it). Press: a short spring to 0.92.
 */
object PlayerKit {
    enum class Kind(val tile: Dp, val icon: Dp, val radius: Dp) {
        COMPACT(36.dp, 20.dp, 12.dp),
        NORMAL(44.dp, 24.dp, 16.dp),
        PRIMARY(48.dp, 26.dp, 18.dp),
    }

    val Rim = 0.5.dp
    val TileFill = Color.White.copy(alpha = 0.06f)
    val TileRim = Color.White.copy(alpha = 0.12f)
    val ActiveFill: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.18f)
    val ActiveRim: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.35f)
    val PrimaryFill: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.10f)
    val PrimaryRim: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.24f)
    const val PressScale = 0.92f

    /** AnymeX's info chips under the title: 12 sp w600 in the accent on 15 % of it, 8 dp corners, 8 / 2 padding. */
    val ChipShape = RoundedCornerShape(8.dp)
    val ChipFill: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.15f)
    val ChipText: TextUnit = 12.sp

    /** The top bar's title: AnymeX titleSmall, 14 sp w600. */
    val TitleText: TextUnit = 14.sp

    /** The play / pause button: an 80 dp target with a 42 dp icon; 32 dp between the centre buttons. */
    val PlaySize = 80.dp
    val PlayIcon = 42.dp
    val CenterGap = 32.dp
    val CenterGapWithSeek = 20.dp

    /** The tray that groups compact tiles: 16 dp corners, a faint fill and rim. */
    val TrayShape = RoundedCornerShape(16.dp)
    val TrayFill = Color.White.copy(alpha = 0.07f)
    val TrayRim = Color.White.copy(alpha = 0.14f)
}

/**
 * Undoes the app-wide text scale (UiScale.TEXT_FACTOR) inside the player so its labels read at AnymeX's sizes.
 * The player sits on video, not in a list, so it keeps its own type scale.
 */
@Composable
internal fun playerSp(sp: TextUnit): TextUnit {
    val sys = androidx.compose.ui.platform.LocalConfiguration.current.fontScale
    val f = dev.asfakul.yumeiro.ui.theme.UiScale.textFactor(sys / dev.asfakul.yumeiro.ui.theme.UiScale.TEXT_FACTOR, dev.asfakul.yumeiro.ui.theme.UiScale.compact)
    return (sp.value / f).sp
}

@Composable
internal fun PlayerTile(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    kind: PlayerKit.Kind = PlayerKit.Kind.COMPACT,
    active: Boolean = false,
    enabledLook: Boolean = true,
    /** Outer slot (touch target); the tile sits in its centre. Defaults to the tile itself. */
    slot: Dp = kind.tile,
    slotHeight: Dp = slot,
    onLongClick: (() -> Unit)? = null,
    longLabel: String? = null,
    iconTint: Color? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) PlayerKit.PressScale else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "tile")
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val shape = RoundedCornerShape(kind.radius)
    val primary = kind == PlayerKit.Kind.PRIMARY
    val fill = when { active -> PlayerKit.ActiveFill; primary -> PlayerKit.PrimaryFill; else -> PlayerKit.TileFill }
    val rim = when { focused -> Color.White; active -> PlayerKit.ActiveRim; primary -> PlayerKit.PrimaryRim; else -> PlayerKit.TileRim }
    val tint = iconTint ?: when {
        active -> SpotifyGreen
        !enabledLook -> Color.White.copy(alpha = 0.4f)
        else -> Color.White.copy(alpha = 0.95f)
    }
    Box(
        modifier
            .size(width = slot, height = slotHeight)
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick ?: { dev.asfakul.yumeiro.ui.components.AppMessages.show(ctx, description) },
                onLongClickLabel = longLabel,
            )
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(kind.tile)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(shape)
                .background(if (pressed) fill.copy(alpha = (fill.alpha + 0.10f).coerceAtMost(1f)) else fill)
                .border(BorderStroke(if (focused) 2.dp else PlayerKit.Rim, rim), shape)
                .testTag("${tag}_tile"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(kind.icon))
        }
    }
}

/** AnymeX's info chip (series, episode, quality) under the player title. */
@Composable
internal fun PlayerInfoChip(text: String, tag: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = SpotifyGreen,
        fontSize = playerSp(PlayerKit.ChipText),
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier.clip(PlayerKit.ChipShape).background(PlayerKit.ChipFill)
            .padding(horizontal = 8.dp, vertical = 2.dp).testTag(tag),
    )
}

/** AnymeX groups the compact tiles in a glass tray. */
@Composable
internal fun PlayerTray(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Row(
        modifier.clip(PlayerKit.TrayShape).background(PlayerKit.TrayFill)
            .border(BorderStroke(PlayerKit.Rim, PlayerKit.TrayRim), PlayerKit.TrayShape)
            .padding(horizontal = 6.dp, vertical = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * r42: the online player's tools (Episodes, Sources, Skip...) sit at the trailing end of the top bar, the way AnymeX
 * places its top buttons. The tray publishes its width here so the title ends before it.
 */
object PlayerTopReserve {
    val width = androidx.compose.runtime.mutableStateOf(0.dp)
}

/** Reports the node's width in dp (the top tray's reserve). */
internal fun Modifier.onSizeChangedDp(density: androidx.compose.ui.unit.Density, onWidth: (Dp) -> Unit): Modifier =
    this.onSizeChanged { onWidth(with(density) { it.width.toDp() }) }
