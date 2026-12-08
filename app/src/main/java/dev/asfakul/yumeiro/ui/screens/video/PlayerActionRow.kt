package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen

/**
 * r37 item 21: the full-screen player's actions, one row of icons under the seek bar (the way AnymeX,
 * Zangetsu and SkyStream place them) instead of a few on the top bar and the rest behind the 3-dot menu.
 * Settings > Video player > Player controls still decides the order and which ones are hidden.
 * r41 item 53: icons only (no labels under them), smaller, so the row is one slim line under the seek bar.
 */
object PlayerActionRowPlan {
    enum class Item { QUALITY, AUDIO, CAPTIONS, SUBTITLES, SPEED, ASPECT, PIP, INFO, ROTATE, LOCK, ROTATE_RESET, SLEEP, ANIME4K, OPEN_IN }

    /** What the row shows, in order. Pure. */
    fun items(
        order: List<VideoPrefs.Control>,
        hidden: Set<VideoPrefs.Control>,
        hasQuality: Boolean,
        pipSupported: Boolean,
        rotated: Boolean,
        hasEnhance: Boolean,
        hasOpenIn: Boolean,
    ): List<Item> = buildList {
        order.forEach { c ->
            if (c in hidden) return@forEach
            when (c) {
                VideoPrefs.Control.QUALITY -> if (hasQuality) add(Item.QUALITY)
                VideoPrefs.Control.AUDIO -> add(Item.AUDIO)
                VideoPrefs.Control.SUBTITLES -> { add(Item.SUBTITLES); add(Item.CAPTIONS) }
                VideoPrefs.Control.SPEED -> add(Item.SPEED)
                VideoPrefs.Control.ASPECT -> add(Item.ASPECT)
                VideoPrefs.Control.PIP -> if (pipSupported) add(Item.PIP)
                VideoPrefs.Control.INFO -> add(Item.INFO)
                VideoPrefs.Control.ROTATE -> add(Item.ROTATE)
                VideoPrefs.Control.LOCK -> add(Item.LOCK)
            }
        }
        if (rotated) add(Item.ROTATE_RESET)
        add(Item.SLEEP)
        if (hasEnhance) add(Item.ANIME4K)
        if (hasOpenIn) add(Item.OPEN_IN)
    }

    /** Test tag of each item; the buttons keep the tags they had on the top bar. */
    fun tag(i: Item): String = when (i) {
        Item.QUALITY -> "video_quality_btn"
        Item.AUDIO -> "video_audio_track_btn"
        Item.CAPTIONS -> "video_cc_btn"
        Item.SUBTITLES -> "video_subtitle_btn"
        Item.SPEED -> "video_speed_btn"
        Item.ASPECT -> "video_aspect_ratio_btn"
        Item.PIP -> "video_pip_btn"
        Item.INFO -> "video_info_btn"
        Item.ROTATE -> "video_rotate_btn"
        Item.LOCK -> "video_screen_lock_btn"
        Item.ROTATE_RESET -> "video_rotate_reset_btn"
        Item.SLEEP -> "video_sleep_timer_btn"
        Item.ANIME4K -> "video_anime4k_btn"
        Item.OPEN_IN -> "video_open_in_btn"
    }

    /** True when the row replaces the top-bar buttons and the 3-dot menu (full screen, kill switch on). */
    fun active(compact: Boolean): Boolean =
        !compact && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_ACTION_ROW)
}

@Composable
fun VideoPlayerActionRow(
    currentSpeed: Float,
    isPipSupported: Boolean,
    qualityLabel: String?,
    captionsOn: Boolean,
    sleepLabel: String?,
    enhanceLabel: String?,
    rotationDegrees: Int,
    onQualityClick: () -> Unit,
    onAudioTrackClick: () -> Unit,
    onCaptionsToggle: () -> Unit,
    onSubtitleClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onSpeedLongClick: () -> Unit,
    onAspectRatioClick: () -> Unit,
    onPipClick: () -> Unit,
    onInfoClick: () -> Unit,
    onRotateClick: () -> Unit,
    onRotateReset: () -> Unit,
    onLockClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onEnhanceClick: () -> Unit,
    onOpenInClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val order by VideoPrefs.controls.collectAsState()
    val hidden by VideoPrefs.hidden.collectAsState()
    val items = remember(order, hidden, qualityLabel != null, isPipSupported, rotationDegrees != 0, enhanceLabel != null, onOpenInClick != null) {
        PlayerActionRowPlan.items(order, hidden, qualityLabel != null, isPipSupported, rotationDegrees != 0, enhanceLabel != null, onOpenInClick != null)
    }
    BoxWithConstraints(modifier.fillMaxWidth().testTag("video_action_row")) {
        val full = maxWidth
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Box(Modifier.widthIn(min = full), contentAlignment = Alignment.Center) {
            // r42: AnymeX measured (MIT, studied, not copied): its compact player buttons are 36 dp tiles with a
            // 20 dp icon, 3 dp apart, grouped in one rounded tray. Here the same visual size, a 44 dp touch height
            // (Material's minimum minus the tray's own padding) and one glass tray with the liquid rim.
            Row(
                Modifier.clip(ActionRowSize.TrayShape)
                    .background(ActionRowSize.TrayFill, ActionRowSize.TrayShape)
                    .border(BorderStroke(0.5.dp, ActionRowSize.TrayRim), ActionRowSize.TrayShape)
                    .padding(horizontal = ActionRowSize.TrayPadH)
                    .testTag("video_action_tray"),
                horizontalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { i ->
                    when (i) {
                        PlayerActionRowPlan.Item.QUALITY -> ActionButton(i, Icons.Default.HighQuality, qualityLabel ?: tr(R.string.quality, "Quality"), tr(R.string.quality, "Quality"), onClick = onQualityClick)
                        PlayerActionRowPlan.Item.AUDIO -> ActionButton(i, Icons.Default.Audiotrack, tr(R.string.pa_audio, "Audio"), tr(R.string.audio_tracks, "Audio tracks"), onClick = onAudioTrackClick)
                        PlayerActionRowPlan.Item.SUBTITLES -> ActionButton(i, Icons.Default.Subtitles, tr(R.string.subtitles, "Subtitles"), tr(R.string.subtitles, "Subtitles"), onClick = onSubtitleClick)
                        PlayerActionRowPlan.Item.CAPTIONS -> ActionButton(i, if (captionsOn) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionDisabled,
                            if (captionsOn) tr(R.string.pa_captions_on, "CC on") else tr(R.string.pa_captions_off, "CC off"),
                            if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"),
                            active = captionsOn, onClick = onCaptionsToggle)
                        PlayerActionRowPlan.Item.SPEED -> ActionButton(i, Icons.Default.Speed, "${currentSpeed}x", tr(R.string.speed, "Speed"),
                            active = currentSpeed != 1f, onClick = onSpeedClick, onLongClick = onSpeedLongClick,
                            longLabel = tr(R.string.switch_between_1x_and_2x, "Switch between 1x and 2x"))
                        PlayerActionRowPlan.Item.ASPECT -> ActionButton(i, Icons.Default.AspectRatio, tr(R.string.pa_fit, "Fit"), tr(R.string.aspect_ratio, "Aspect ratio"), onClick = onAspectRatioClick)
                        PlayerActionRowPlan.Item.PIP -> ActionButton(i, Icons.Default.PictureInPicture, tr(R.string.pa_pip, "PiP"), tr(R.string.picture_in_picture_2, "Picture-in-picture"), onClick = onPipClick)
                        PlayerActionRowPlan.Item.INFO -> ActionButton(i, Icons.Outlined.Movie, tr(R.string.pa_details, "Details"), tr(R.string.video_details, "Video details"), onClick = onInfoClick)
                        PlayerActionRowPlan.Item.ROTATE -> ActionButton(i, Icons.Default.Rotate90DegreesCw,
                            if (rotationDegrees == 0) tr(R.string.pa_rotate, "Rotate") else "${rotationDegrees}°", tr(R.string.rotate_video, "Rotate video"),
                            active = rotationDegrees != 0, onClick = onRotateClick)
                        PlayerActionRowPlan.Item.ROTATE_RESET -> ActionButton(i, Icons.Default.Rotate90DegreesCcw, tr(R.string.pa_upright, "Upright"), tr(R.string.reset_rotation_2, "Reset rotation"), onClick = onRotateReset)
                        PlayerActionRowPlan.Item.LOCK -> ActionButton(i, Icons.Default.LockOpen, tr(R.string.pa_lock, "Lock"), tr(R.string.lock_controls, "Lock controls"), onClick = onLockClick)
                        PlayerActionRowPlan.Item.SLEEP -> ActionButton(i, Icons.Default.Bedtime, sleepLabel ?: tr(R.string.pa_sleep, "Sleep"), tr(R.string.sleep_timer, "Sleep timer"),
                            active = sleepLabel != null, onClick = onSleepTimerClick)
                        PlayerActionRowPlan.Item.ANIME4K -> ActionButton(i, Icons.Default.AutoFixHigh, tr(R.string.anime4k, "Anime4K"), tr(R.string.anime4k, "Anime4K") + (enhanceLabel?.let { ", $it" } ?: ""),
                            active = enhanceLabel != null && enhanceLabel != tr(R.string.off, "Off"), onClick = onEnhanceClick)
                        PlayerActionRowPlan.Item.OPEN_IN -> ActionButton(i, Icons.AutoMirrored.Filled.OpenInNew, tr(R.string.oi_open_in, "Open in…"), tr(R.string.oi_open_in, "Open in…"), onClick = { onOpenInClick?.invoke() })
                    }
                }
            }
            }
        }
    }
}

/**
 * One action. r41 item 53 + r42: icon only, AnymeX's measures (a 36 dp tile, a 20 dp icon in a 42 x 44 dp slot), no label; the
 * name is read out (content description) and shown as the app's one message on long-press. An active setting is drawn in
 * the accent with a dot under the icon; a focused button (TV, keyboard) gets a white ring.
 */
@Composable
private fun ActionButton(
    item: PlayerActionRowPlan.Item,
    icon: ImageVector,
    @Suppress("UNUSED_PARAMETER") label: String,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    longLabel: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    run {
        Box(
            Modifier
                .size(width = ActionRowSize.Width, height = ActionRowSize.Height)
                .clip(ActionRowSize.TileShape)
                .combinedClickable(
                    interactionSource = source,
                    indication = androidx.compose.material3.ripple(bounded = false, radius = 19.dp),
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = onLongClick ?: { dev.asfakul.yumeiro.ui.components.AppMessages.show(ctx, description) },
                    onLongClickLabel = longLabel,
                )
                .semantics { contentDescription = description }
                .testTag(PlayerActionRowPlan.tag(item)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(ActionRowSize.Tile).clip(ActionRowSize.TileShape)
                    .background(if (active) SpotifyGreen.copy(alpha = 0.20f) else Color.Transparent)
                    .then(if (focused) Modifier.border(BorderStroke(2.dp, Color.White), ActionRowSize.TileShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (active) SpotifyGreen else Color.White.copy(alpha = 0.92f), modifier = Modifier.size(ActionRowSize.Icon))
            }
            if (active) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).size(4.dp).clip(CircleShape).background(SpotifyGreen))
        }
    }
}

/**
 * r41 item 53 + r42: the action row's sizes, from AnymeX's player (ControlButton compact: a 36 dp tile, a 20 dp icon,
 * 3 dp margins, so 42 dp from one button to the next; the tray: 8 dp sides, 16 dp corners). The touch slot is 42 x 44.
 */
object ActionRowSize {
    val Width = 42.dp
    val Height = 44.dp
    val Tile = 36.dp
    val Icon = 20.dp
    val TileShape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    val TrayShape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val TrayPadH = 6.dp
    val TrayFill = Color.White.copy(alpha = 0.07f)
    val TrayRim = Color.White.copy(alpha = 0.14f)
}
