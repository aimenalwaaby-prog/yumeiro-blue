/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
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
import androidx.compose.material.icons.outlined.Info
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sign

/** r31 §3: the Yumix banner holds five titles. */
internal const val COVER_FLOW_CARDS = 5

/**
 * Pure geometry of the cover-flow (unit tested): every card sits at a signed distance `d` from
 * the centre, in card steps, on a ring so the five cards loop without an end.
 */
internal object CoverFlow {
    /** Distance of card [i] from the position [pos] on a ring of [n] cards, in (-n/2, n/2]. */
    fun ringDistance(i: Int, pos: Float, n: Int): Float {
        if (n <= 1) return i - pos
        var d = (i - pos) % n
        if (d > n / 2f) d -= n
        if (d <= -n / 2f) d += n
        return d
    }

    /** The card in the middle at [pos]. */
    fun index(pos: Float, n: Int): Int = if (n <= 0) 0 else Math.floorMod(round(pos).toInt(), n)

    /** Where a release ends: the nearest card, or one card on for a quick flick ([velocity] in cards per second). */
    fun settle(pos: Float, velocity: Float): Float = when {
        velocity > FLICK -> kotlin.math.floor(pos) + 1f
        velocity < -FLICK -> kotlin.math.ceil(pos) - 1f
        else -> round(pos)
    }

    /** Sideways place in card widths: neighbours tuck in close, the outer pair peeks from behind them. */
    fun offsetX(d: Float): Float {
        val a = abs(d)
        return sign(d) * (0.64f * min(a, 1f) + 0.40f * (min(a, 2f) - 1f).coerceAtLeast(0f) + 0.2f * (a - 2f).coerceAtLeast(0f))
    }

    fun scale(d: Float): Float = 1f - 0.15f * min(abs(d), 2f)

    /** The 3D turn: side cards face the middle. */
    fun rotationY(d: Float): Float = -d.coerceIn(-1.5f, 1.5f) * 34f

    /** The fan: side cards tilt outwards like a hand of cards and sit a little lower. */
    fun rotationZ(d: Float): Float = d.coerceIn(-2f, 2f) * 3.5f
    fun offsetY(d: Float): Float = 0.045f * min(abs(d), 2f)

    fun alpha(d: Float): Float = (2.6f - abs(d)).coerceIn(0f, 1f)

    /** How much the side cards dim so the middle one leads. */
    fun dim(d: Float): Float = 0.38f * min(abs(d), 1.5f) / 1.5f

    /** Paint order: the middle card on top, then its neighbours. */
    fun layer(d: Float): Float = -round(abs(d) * 2f)

    const val STEP = 0.64f
    private const val FLICK = 0.9f
}

/**
 * r31 §3: the Yumix banner, a 3D fan cover-flow of five titles. It runs edge to edge from the top
 * of the screen (the status bar and the floating header sit over its blurred backdrop); [topPad]
 * keeps the cards below them. The only action is "View details". Swipe, tap a side card, or use
 * the D-pad to move it; it moves on by itself every few seconds unless touched, focused, the app is
 * in the background or motion is reduced.
 */
@Composable
internal fun YumixCoverFlow(
    items: List<OnlineItem>,
    onDetails: (OnlineItem) -> Unit,
    topPad: Dp,
    modifier: Modifier = Modifier,
    /** Titles that came from a "latest episodes" row (labelled New episode). */
    newKeys: Set<String> = emptySet(),
) {
    val cards = remember(items) { items.take(COVER_FLOW_CARDS) }
    val n = cards.size
    if (n == 0) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    val pos = remember { Animatable(0f) }
    val cur by remember(n) { derivedStateOf { CoverFlow.index(pos.value, n) } }
    var held by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val reduced = remember { dev.asfakul.yumeiro.ui.components.isReducedMotion(context) }
    val lowEnd = remember { dev.asfakul.yumeiro.DeviceClass.lowEnd || dev.asfakul.yumeiro.ui.components.Entrance.lowRam(context) }
    val started = dev.asfakul.yumeiro.ui.components.rememberIsStarted()
    val moveSpec = if (reduced) snap() else spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f)
    fun step(by: Int) { scope.launch { pos.animateTo(round(pos.targetValue) + by, moveSpec) } }
    fun bring(i: Int) { step(round(CoverFlow.ringDistance(i, pos.value, n)).toInt()) }
    LaunchedEffect(n, held, focused, reduced, started) {
        if (n < 2 || !started || held || focused || reduced) return@LaunchedEffect
        while (true) {
            delay(6_500)
            if (!pos.isRunning && dev.asfakul.yumeiro.player.HeatGuard.allowDecorativeMotion()) {
                pos.animateTo(round(pos.value) + 1f, tween(720, easing = FastOutSlowInEasing))
            }
        }
    }
    val cardShape = yuRound(20)
    BoxWithConstraints(modifier.fillMaxWidth().testTag("online_hero")) {
        val wide = maxWidth > 600.dp
        // Short screens (TV, landscape) keep the caption and View details on screen: the card
        // takes at most 44% of the screen height.
        val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
        val cardW = minOf(if (wide) 196.dp else (maxWidth * 0.5f).coerceIn(148.dp, 232.dp), screenH * 0.44f / 1.5f)
        val cardH = cardW * 1.5f
        val cardWpx = with(density) { cardW.toPx() }
        val cardHpx = with(density) { cardH.toPx() }
        val stepPx = cardWpx * CoverFlow.STEP
        // The backdrop: the middle title, blurred and washed into the page colour, under the status bar and header.
        // A3: with a photo backdrop the wash used to end in the solid page colour, a black band
        // across the photo, and its top edge cut a hard line under the header. With a photo the
        // whole backdrop now fades out at both edges so the photo shows through seamlessly.
        val photoOn = dev.asfakul.yumeiro.ui.theme.rememberBackdropPhoto().value != null
        Box(
            Modifier.matchParentSize().clipToBounds().then(
                if (!photoOn) Modifier else Modifier
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black, 0.62f to Color.Black, 1f to Color.Transparent),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                        )
                    },
            ),
        ) {
            if (!lowEnd) Crossfade(cards[cur], animationSpec = tween(if (reduced) 0 else 480), label = "yumix_cover_backdrop") { item ->
                PosterImage(
                    item.posterUrl, item.posterHeaders,
                    Modifier.fillMaxSize()
                        .then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(40.dp) else Modifier)
                        .graphicsLayer { alpha = if (android.os.Build.VERSION.SDK_INT >= 31) (if (p.isDark) 0.62f else 0.5f) else 0.22f },
                )
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to p.background.copy(alpha = 0.35f),
                0.45f to p.background.copy(alpha = 0.18f),
                0.78f to p.background.copy(alpha = 0.72f),
                1f to p.background,
            )))
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(topPad + 12.dp))
            Box(
                Modifier.fillMaxWidth().height(cardH + 28.dp)
                    .onFocusChanged { if (focused != it.hasFocus) focused = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            // The first card lets Left through, so the TV rail stays one press away.
                            Key.DirectionLeft -> if (cur == 0) false else { step(-1); true }
                            Key.DirectionRight -> { step(1); true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onDetails(cards[cur]); true }
                            else -> false
                        }
                    }
                    .semantics {
                        contentDescription = tr(R.string.coverflow_label, "Featured titles, %1\$d of %2\$d", cur + 1, n) + ". " + cards[cur].name
                        onClick(tr(R.string.view_details, "View details")) { onDetails(cards[cur]); true }
                        customActions = listOf(
                            CustomAccessibilityAction(tr(R.string.next, "Next")) { step(1); true },
                            CustomAccessibilityAction(tr(R.string.previous, "Previous")) { step(-1); true },
                        )
                    }
                    .focusable()
                    .testTag("online_hero_strip")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false); held = true
                            waitForUpOrCancellation(); held = false
                        }
                    }
                    .pointerInput(n, stepPx) {
                        val tracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = { tracker.resetTracking(); scope.launch { pos.stop() } },
                            onDragEnd = {
                                val v = -tracker.calculateVelocity().x / stepPx
                                scope.launch { pos.animateTo(CoverFlow.settle(pos.value, v), moveSpec, initialVelocity = v) }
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
                cards.forEachIndexed { i, item ->
                    key(item.key) {
                        val layer by remember(i, n) { derivedStateOf { CoverFlow.layer(CoverFlow.ringDistance(i, pos.value, n)) } }
                        val isNew = item.key in newKeys
                        Box(
                            Modifier.zIndex(layer).size(cardW, cardH)
                                .graphicsLayer {
                                    val d = CoverFlow.ringDistance(i, pos.value, n)
                                    translationX = CoverFlow.offsetX(d) * cardWpx
                                    translationY = CoverFlow.offsetY(d) * cardHpx
                                    val s = CoverFlow.scale(d); scaleX = s; scaleY = s
                                    rotationY = CoverFlow.rotationY(d)
                                    rotationZ = CoverFlow.rotationZ(d)
                                    alpha = CoverFlow.alpha(d)
                                    cameraDistance = 14f * density.density
                                    shadowElevation = if (lowEnd) 0f else (1f - min(abs(d), 1f)) * 14.dp.toPx()
                                    shape = cardShape; clip = true
                                }
                                .drawWithContent {
                                    drawContent()
                                    val d = CoverFlow.ringDistance(i, pos.value, n)
                                    val dim = CoverFlow.dim(d)
                                    if (dim > 0.01f) drawRect(Color.Black.copy(alpha = dim))
                                    if (focused && abs(d) < 0.5f) drawRoundRect(p.accent, style = Stroke(3.dp.toPx()), cornerRadius = CornerRadius(20.dp.toPx()))
                                }
                                .background(p.surfaceContainer)
                                .pointerInput(i, n) { detectTapGestures { if (i == cur) onDetails(item) else bring(i) } }
                                .testTag(if (i == cur) "online_hero_card" else "online_hero_side"),
                        ) {
                            PosterImage(item.posterUrl, item.posterHeaders, Modifier.fillMaxSize())
                            if (isNew) Text(
                                tr(R.string.new_episode, "New episode"), color = p.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                modifier = Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(50)).background(p.accent).padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            AnimatedContent(
                cards[cur],
                transitionSpec = { fadeIn(tween(if (reduced) 0 else 220)) togetherWith fadeOut(tween(if (reduced) 0 else 140)) },
                contentKey = { it.key },
                label = "yumix_cover_caption",
            ) { item ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val kana = dev.asfakul.yumeiro.ui.components.kanaEnabled()
                    val isNew = item.key in newKeys
                    Text(
                        (if (kana) (if (isNew) "新着 · " else "注目 · ") else "") +
                            (if (isNew) tr(R.string.new_episode, "New episode") else tr(R.string.spotlight, "Spotlight")).uppercase(),
                        color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(item.name, color = p.textPrimary, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.testTag("online_hero_title"))
                    Spacer(Modifier.height(2.dp))
                    val tags = remember(item.key) {
                        (if (dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.YUMIX_TAG_SECTIONS)) YumixFeed.heroTags(item)
                        else listOfNotNull(item.type, item.quality?.takeIf { it.isNotBlank() && it != "Unknown" })) +
                            listOfNotNull(item.score?.takeIf { it > 0 }?.let { "★ %.1f".format(java.util.Locale.US, it) }) + item.api
                    }
                    Text(tags.joinToString("  ·  "), color = p.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onDetails(cards[cur]) }, shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                contentPadding = PaddingValues(start = 16.dp, end = 20.dp),
                modifier = Modifier.height(44.dp).testTag("online_hero_details"),
            ) {
                Icon(Icons.Outlined.Info, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr(R.string.view_details, "View details"), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            }
            if (n > 1) Row(Modifier.padding(top = 12.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(n) { i ->
                    val sel = i == cur
                    val w by animateDpAsState(if (sel) 18.dp else 6.dp, tween(if (reduced) 0 else 220), label = "yumix_cover_dot")
                    val c by animateColorAsState(if (sel) p.accent else p.textTertiary.copy(alpha = 0.4f), tween(if (reduced) 0 else 220), label = "yumix_cover_dotc")
                    Box(Modifier.height(5.dp).width(w).clip(CircleShape).background(c))
                }
            }
        }
    }
}
