/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.screens.online.CoverFlow
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

/**
 * r41 item 52: the Telegram Home spotlight. The same 3D fan cover-flow as the Yumix banner (one shared geometry,
 * [CoverFlow]: side cards turn to face the middle, tilt out like a hand of cards and dim), with 16:9 video cards from
 * every channel and group ([dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed.spotlight]). Under the cards: the chat,
 * the video's title and Watch now. Swipe, tap a side card, or use the D-pad; it moves on by itself every few seconds
 * unless touched, focused, in the background, too hot or motion is reduced.
 */
@Composable
internal fun TgSpotlight(
    videos: List<TgVideo>,
    /** A video's picture file (Telegram's thumbnail) by its file id. */
    thumb: suspend (Int) -> String?,
    chatTitle: (Long) -> String,
    onPlay: (TgVideo) -> Unit,
    modifier: Modifier = Modifier,
    /** r42: the banner's Details button and a long press on the front card. */
    onDetails: ((TgVideo) -> Unit)? = null,
) {
    val n = videos.size
    if (n == 0) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val pos = remember { Animatable(0f) }
    val cur by remember(n) { derivedStateOf { CoverFlow.index(pos.value, n) } }
    var held by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val lowEnd = remember { dev.asfakul.yumeiro.DeviceClass.lowEnd || dev.asfakul.yumeiro.ui.components.Entrance.lowRam(context) }
    val started = dev.asfakul.yumeiro.ui.components.rememberIsStarted()
    val moveSpec = if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f)
    fun step(by: Int) { scope.launch { pos.animateTo(round(pos.targetValue) + by, moveSpec) } }
    fun bring(i: Int) { step(round(CoverFlow.ringDistance(i, pos.value, n)).toInt()) }
    LaunchedEffect(n, held, focused, reduced, started) {
        if (n < 2 || !started || held || focused || reduced) return@LaunchedEffect
        while (true) {
            delay(AUTO_MS)
            if (!pos.isRunning && dev.asfakul.yumeiro.player.HeatGuard.allowDecorativeMotion()) {
                pos.animateTo(round(pos.value) + 1f, tween(720, easing = FastOutSlowInEasing))
            }
        }
    }
    val cardShape = yuRound(18)
    BoxWithConstraints(modifier.fillMaxWidth().testTag("tg_spotlight")) {
        val wide = maxWidth > 600.dp
        val cardW = if (wide) 360.dp else (maxWidth * 0.70f).coerceIn(200.dp, 340.dp)
        val cardH = cardW * 9f / 16f
        val cardWpx = with(density) { cardW.toPx() }
        val cardHpx = with(density) { cardH.toPx() }
        val stepPx = cardWpx * CoverFlow.STEP
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.fillMaxWidth().height(cardH + 28.dp)
                    .onFocusChanged { if (focused != it.hasFocus) focused = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> if (cur == 0) false else { step(-1); true }
                            Key.DirectionRight -> { step(1); true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onPlay(videos[cur]); true }
                            else -> false
                        }
                    }
                    .semantics {
                        contentDescription = tr(R.string.coverflow_label, "Featured titles, %1\$d of %2\$d", cur + 1, n) + ". " +
                            TgPlay.title(videos[cur], chatTitle(videos[cur].chatId))
                        onClick(tr(R.string.watch_now, "Watch now")) { onPlay(videos[cur]); true }
                        customActions = listOf(
                            CustomAccessibilityAction(tr(R.string.next, "Next")) { step(1); true },
                            CustomAccessibilityAction(tr(R.string.previous, "Previous")) { step(-1); true },
                        )
                    }
                    .focusable()
                    .testTag("tg_spotlight_strip")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false); held = true
                            waitForUpOrCancellation(); held = false
                        }
                    }
                    .pointerInput(n, stepPx) {
                        val tracker = VelocityTracker()
                        var from = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { tracker.resetTracking(); from = round(pos.value); scope.launch { pos.stop() } },
                            onDragEnd = {
                                val v = -tracker.calculateVelocity().x / stepPx
                                // One swipe moves one title, however hard the flick (a calm, predictable spotlight).
                                val to = CoverFlow.settle(pos.value, v).coerceIn(from - 1f, from + 1f)
                                scope.launch { pos.animateTo(to, moveSpec, initialVelocity = v) }
                            },
                            onDragCancel = { scope.launch { pos.animateTo(round(pos.value), moveSpec) } },
                        ) { change, dx ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            scope.launch { pos.snapTo(pos.value - dx / stepPx) }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                videos.forEachIndexed { i, v ->
                    key(v.chatId, v.messageId) {
                        val layer by remember(i, n) { derivedStateOf { CoverFlow.layer(CoverFlow.ringDistance(i, pos.value, n)) } }
                        // r42: the sharp picture of the title when Yumeiro knows it (TgArt), else Telegram's own.
                        val known = rememberTgKnown(v)
                        Box(
                            Modifier.zIndex(layer).size(cardW, cardH)
                                .graphicsLayer {
                                    val d = CoverFlow.ringDistance(i, pos.value, n)
                                    translationX = CoverFlow.offsetX(d) * cardWpx * WIDE_SPREAD
                                    translationY = CoverFlow.offsetY(d) * cardHpx
                                    val s = CoverFlow.scale(d); scaleX = s; scaleY = s
                                    rotationY = CoverFlow.rotationY(d)
                                    rotationZ = CoverFlow.rotationZ(d)
                                    alpha = CoverFlow.alpha(d)
                                    cameraDistance = 14f * density.density
                                    shadowElevation = if (lowEnd) 0f else (1f - min(abs(d), 1f)) * 12.dp.toPx()
                                    shape = cardShape; clip = true
                                }
                                .drawWithContent {
                                    drawContent()
                                    val d = CoverFlow.ringDistance(i, pos.value, n)
                                    val dim = CoverFlow.dim(d)
                                    if (dim > 0.01f) drawRect(Color.Black.copy(alpha = dim))
                                    if (focused && abs(d) < 0.5f) drawRoundRect(p.accent, style = Stroke(3.dp.toPx()), cornerRadius = CornerRadius(18.dp.toPx()))
                                }
                                .background(p.surfaceContainer)
                                .pointerInput(i, n) {
                                    detectTapGestures(
                                        onLongPress = { if (i == cur) onDetails?.invoke(v) },
                                        onTap = { if (i == cur) onPlay(v) else bring(i) },
                                    )
                                }
                                .testTag(if (i == cur) "tg_spotlight_card" else "tg_spotlight_side"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.PlayArrow, null, tint = p.textTertiary, modifier = Modifier.size(34.dp))
                            // Drawn at the front card's full size in pixels (side cards are the same card, scaled down).
                            TgArt(v, known.details, cardWpx.toInt(), thumb, Modifier.fillMaxSize())
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
                            tileBadges(v).takeIf { it.isNotBlank() }?.let { b ->
                                Text(
                                    b, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(yuRound(6))
                                        .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            AnimatedContent(
                videos[cur],
                transitionSpec = { fadeIn(tween(if (reduced) 0 else 220)) togetherWith fadeOut(tween(if (reduced) 0 else 140)) },
                contentKey = { it.chatId to it.messageId },
                label = "tg_spotlight_caption",
            ) { v ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val chat = chatTitle(v.chatId).ifBlank { tr(R.string.telegram, "Telegram") }
                    Text(
                        (if (dev.asfakul.yumeiro.ui.components.kanaEnabled()) "注目 · " else "") + chat.uppercase(),
                        color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("tg_spotlight_chat"),
                    )
                    Spacer(Modifier.height(3.dp))
                    val known = rememberTgKnown(v)
                    Text(
                        TgFacts.title(known.details, known.guess, TgPlay.title(v, chat)), color = p.textPrimary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Black,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.testTag("tg_spotlight_title"),
                    )
                    // r42: the facts line, the score and two lines of overview, the same height on every page so the
                    // buttons under them never jump as the cards move.
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TgFacts.score(known.details)?.let { sc ->
                            Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFC94D), modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(sc, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.testTag("tg_spotlight_score"))
                            Text("  ·  ", color = p.textTertiary, fontSize = 12.sp, maxLines = 1)
                        }
                        Text(
                            TgFacts.line(known.kindWord(), known.details, known.guess, v), color = p.textSecondary, fontSize = 12.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("tg_spotlight_facts"),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        known.details?.synopsis.orEmpty(), color = p.textTertiary, fontSize = 12.sp, lineHeight = 17.sp, minLines = 2, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.testTag("tg_spotlight_overview"),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { onPlay(videos[cur]) }, shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                    modifier = Modifier.height(40.dp).testTag("tg_spotlight_watch"),
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.watch_now, "Watch now"), fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                }
                onDetails?.let { open ->
                    dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
                        onClick = { open(videos[cur]) }, shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                        modifier = Modifier.height(40.dp).testTag("tg_spotlight_details"),
                    ) {
                        Icon(Icons.Rounded.Info, null, tint = p.textPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr(R.string.details, "Details"), color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
            if (n > 1) Row(Modifier.padding(top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(n) { i ->
                    val sel = i == cur
                    val w by animateDpAsState(if (sel) 18.dp else 6.dp, tween(if (reduced) 0 else 220), label = "tg_spot_dot")
                    val c by animateColorAsState(if (sel) p.accent else p.textTertiary.copy(alpha = 0.4f), tween(if (reduced) 0 else 220), label = "tg_spot_dotc")
                    Box(Modifier.height(5.dp).width(w).clip(CircleShape).background(c))
                }
            }
        }
    }
}

/** Seconds between automatic moves, and how far the wide cards spread (a 16:9 card needs less overlap than a poster). */
private const val AUTO_MS = 6_500L
private const val WIDE_SPREAD = 0.82f
