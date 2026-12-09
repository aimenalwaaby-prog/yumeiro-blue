/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.components.formatDuration
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import kotlin.math.abs
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * Slim vertical level bar (like the phone's own volume slider): percentage on top, a thin rounded
 * track that fills from the bottom, and the icon underneath. Used for brightness and volume.
 */
@Composable
private fun VerticalLevelBar(
    level: Float,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    number: Int? = null,
    fill: Color? = null,
) {
    val animated by androidx.compose.animation.core.animateFloatAsState(level.coerceIn(0f, 1f), androidx.compose.animation.core.tween(90), label = "level")
    val accent = fill ?: dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent
    // Phone-style linear level: a hairline track with a glowing gold fill, no box behind it.
    val shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 8f)
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(32.dp)
            .padding(vertical = 8.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${number ?: (animated * 100).toInt()}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(shadow = shadow),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.weight(1f).width(3.dp).clip(yuRound(2)).background(Color.White.copy(alpha = 0.28f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(animated).clip(yuRound(2)).background(accent))
        }
        Spacer(Modifier.height(8.dp))
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun BrightnessHUD(
    brightness: Float,
    isVisible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + androidx.compose.animation.slideInHorizontally { -it / 2 },
        exit = fadeOut() + androidx.compose.animation.slideOutHorizontally { -it / 2 },
        modifier = modifier
    ) {
        VerticalLevelBar(brightness, Icons.Default.BrightnessMedium, tr(R.string.brightness, "Brightness"), "brightness_hud")
    }
}

@Composable
fun VolumeHUD(
    volumeLevel: Int,
    maxVolume: Int,
    isVisible: Boolean,
    modifier: Modifier = Modifier,
    /** F-06: 0..1 above the system maximum (100..200 %). */
    boost: Float = 0f,
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + androidx.compose.animation.slideInHorizontally { it / 2 },
        exit = fadeOut() + androidx.compose.animation.slideOutHorizontally { it / 2 },
        modifier = modifier
    ) {
        val safeMax = if (maxVolume > 0) maxVolume else 1
        val ratio = (volumeLevel.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)
        val icon = when {
            volumeLevel == 0 -> Icons.AutoMirrored.Filled.VolumeMute
            ratio < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
            else -> Icons.AutoMirrored.Filled.VolumeUp
        }
        if (boost > 0f) {
            // F-06: the bar shows 100-200 %, in a warm warning colour, with a hearing warning beside it.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.loud_protect_your_hearing), color = dev.asfakul.yumeiro.ui.theme.OnDangerContainerTone, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(end = 6.dp).clip(yuRound(8)).background(dev.asfakul.yumeiro.ui.theme.DangerContainerTone.copy(alpha = 0.92f)).padding(horizontal = 8.dp, vertical = 4.dp).testTag("volume_boost_warning"),
                )
                VerticalLevelBar(boost, icon, tr(R.string.volume_boost, "Volume boost"), "volume_hud", number = dev.asfakul.yumeiro.player.VolumeBoost.percent(volumeLevel, maxVolume, boost), fill = Color(0xFFFF8A3D))
            }
        } else VerticalLevelBar(ratio, icon, tr(R.string.volume, "Volume"), "volume_hud")
    }
}

@Composable
fun ScrubSeekHUD(
    targetTimeMs: Long,
    durationMs: Long,
    deltaMs: Long,
    isVisible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + scaleIn(initialScale = 0.9f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier
    ) {
        val isForward = deltaMs >= 0
        val safeDur = if (durationMs > 0) durationMs else 1L
        val progress = (targetTimeMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
        val deltaSign = if (isForward) "+" else "-"
        val formattedDelta = "$deltaSign${formatDuration(abs(deltaMs))}"

        Surface(
            shape = yuRound(18),
            color = Color.Black.copy(alpha = 0.85f),
            tonalElevation = 8.dp,
            modifier = Modifier.testTag("scrub_seek_hud")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isForward) Icons.Default.FastForward else Icons.Default.FastRewind,
                        contentDescription = if (isForward) tr(R.string.forward, "Forward") else tr(R.string.rewind, "Rewind"),
                        tint = SpotifyGreen,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "[$formattedDelta]",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SpotifyGreen
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${formatDuration(targetTimeMs)} / ${formatDuration(durationMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .width(130.dp)
                        .height(6.dp)
                        .clip(yuRound(3)),
                    color = SpotifyGreen,
                    trackColor = Color.White.copy(alpha = 0.25f),
                )
            }
        }
    }
}

@Composable
fun DoubleTapFeedback(
    isForward: Boolean,
    isVisible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + scaleIn(initialScale = 0.7f),
        exit = fadeOut() + scaleOut(targetScale = 0.8f),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.70f),
            modifier = Modifier
                .size(76.dp)
                .testTag(if (isForward) "double_tap_forward_hud" else "double_tap_rewind_hud")
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (isForward) Icons.Default.FastForward else Icons.Default.FastRewind,
                    contentDescription = if (isForward) "+10s" else "-10s",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = if (isForward) "+10s" else "-10s",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * The player's short notes ("Quality: 720p", "Captions on"). r31 §2: drawn with the app's one toast,
 * [dev.asfakul.yumeiro.ui.components.AppMessagePill], with the same motion; only its place (above the seek bar) differs.
 */
@Composable
fun ToastHUD(
    message: String,
    isVisible: Boolean,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
) {
    val msg = androidx.compose.runtime.remember(message) {
        dev.asfakul.yumeiro.ui.components.AppMessages.Message(id = 0L, text = message, kind = dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO, actionLabel = null, action = null, durationMs = 2_200L)
    }
    AnimatedVisibility(
        visible = isVisible && message.isNotBlank(),
        enter = dev.asfakul.yumeiro.ui.components.AppMessageEnter,
        exit = dev.asfakul.yumeiro.ui.components.AppMessageExit,
        modifier = modifier,
    ) {
        dev.asfakul.yumeiro.ui.components.AppMessagePill(msg, onDismiss = onDismiss, tag = "toast_hud")
    }
}

/** r42: where the resume notice sits: the picture's centre, moved under the play button while the controls show. */
object ResumePillPlace {
    /** Half the 80 dp play target, a 14 dp gap, half the 34 dp pill. */
    val Drop = 71.dp
    /** Docked player: half its 50 dp play button, 10 dp, half the pill. */
    val DropDocked = 52.dp
    val Height = 34.dp
    val TextSp = 13f
}

/**
 * The "Resumed at 12:34 · Start over · x" notice. r42: smaller (a 34 dp glass pill, 13 sp, compact Start over and
 * close), the same language as the player's chips.
 */
@Composable
fun ResumePill(
    playbackPositionMs: Long,
    onRestart: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val palette = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val accent = if (palette.isDark) palette.accentBright else palette.accent
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(ResumePillPlace.Height / 2)
    Surface(
        shape = shape,
        color = dev.asfakul.yumeiro.ui.theme.PlayerCardTone,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, palette.textPrimary.copy(alpha = 0.12f)),
        modifier = modifier.height(ResumePillPlace.Height).testTag("video_resume_pill")
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.resumed_at, formatDuration(playbackPositionMs)),
                fontSize = playerSp(ResumePillPlace.TextSp.sp),
                color = palette.textPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                Modifier.height(26.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onRestart)
                    .padding(horizontal = 10.dp)
                    .testTag("video_resume_start_over"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Replay, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                if (!compact) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.start_over), color = accent, fontSize = playerSp(12.sp), fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Box(
                Modifier.minimumInteractiveComponentSize().size(30.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onDismiss)
                    .testTag("video_resume_dismiss"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.dismiss_resume_notice),
                    tint = palette.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
