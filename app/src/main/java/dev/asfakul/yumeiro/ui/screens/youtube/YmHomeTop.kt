/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.youtube

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.YuMotion
import dev.asfakul.yumeiro.ui.components.a11yLabel
import dev.asfakul.yumeiro.ui.components.reducedMotion
import dev.asfakul.yumeiro.ui.feed.feedCard
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.Manrope
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.music.YmBrowse
import dev.asfakul.yumeiro.youtube.music.YmItem
import dev.asfakul.yumeiro.youtube.music.YmShelf
import kotlin.math.absoluteValue

/**
 * r44 music (click to play): the song's stream starts loading the moment a finger touches it or a TV remote
 * focuses it, before the tap is complete. Does not consume the touch (the click still happens as before).
 */
internal fun Modifier.ymWarm(videoId: String): Modifier = composed {
    val app = LocalContext.current.applicationContext
    this
        .pointerInput(videoId) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                YouTube.warm(app, videoId)
            }
        }
        .onFocusChanged { if (it.isFocused) YouTube.warm(app, videoId) }
}

/**
 * r44 music: the speed dial, a grid of songs one tap away at the top of Home: pinned songs first (a pin
 * mark on them), then filled from the listening history and Quick picks. Long-press opens the song menu
 * (pin or unpin there). Offline, songs that are not downloaded are dimmed.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun YmSpeedDial(
    tiles: List<YtItem>, pinnedIds: Set<String>, playable: (String) -> Boolean,
    onPlay: (YtItem) -> Unit, onMenu: (YtItem) -> Unit,
) {
    if (tiles.isEmpty()) return
    val currentId = dev.asfakul.yumeiro.ui.components.LocalCurrentTrackId.current
    val playing = dev.asfakul.yumeiro.ui.components.LocalIsPlaying.current
    val haptics = LocalHapticFeedback.current
    val accent = LocalMtPalette.current.accent
    Column(Modifier.fillMaxWidth().testTag("ym_speed_dial")) {
        YmSectionTitle(tr(R.string.sd_title, "Speed dial"), tr(R.string.sd_sub, "Pin songs from their menu"))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val cols = if (maxWidth > 600.dp) 6 else 3
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tiles.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { item ->
                            val current = currentId == "yt:${item.id}"
                            val ok = playable(item.id)
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).clip(yuRound(14))
                                    .graphicsLayer { alpha = if (ok) 1f else 0.45f }
                                    .ymWarm(item.id)
                                    .combinedClickable(
                                        onClickLabel = tr(R.string.play, "Play"),
                                        onLongClickLabel = tr(R.string.sd_menu, "Song menu"),
                                        onLongClick = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onMenu(item) },
                                        onClick = { onPlay(item) },
                                    )
                                    .a11yLabel(item.title, item.channel.removeSuffix(" - Topic"))
                                    .feedCard("ytmusic", "dial" + item.id)
                                    .testTag("ym_dial_tile"),
                            ) {
                                PosterImage(item.thumbnail, emptyMap(), Modifier.fillMaxSize(), Icons.Default.MusicNote)
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
                                if (current) Box(Modifier.fillMaxSize().background(accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                                    dev.asfakul.yumeiro.ui.components.EqualizerBars(Color.White, Modifier.size(22.dp), playing = playing)
                                }
                                if (item.id in pinnedIds) Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).testTag("ym_dial_pin"),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Default.PushPin, null, tint = Color.White, modifier = Modifier.size(12.dp)) }
                                Text(
                                    item.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 14.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 7.dp),
                                )
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/**
 * r44 music: the hero carousel under the speed dial: the first shelf of albums, playlists or songs on Home as
 * large cards that swipe one at a time, the next card peeking in. A card plays the song or opens the page.
 */
@Composable
internal fun YmHero(shelf: YmShelf, onOpen: (YmBrowse) -> Unit, onSong: (YmItem.Song) -> Unit, onMenu: (YmItem.Song) -> Unit) {
    val items = shelf.items.filter { it is YmItem.Song || it is YmItem.Collection }.take(8)
    if (items.isEmpty()) return
    val p = LocalMtPalette.current
    val reduced = reducedMotion()
    val pager = rememberPagerState { items.size }
    Column(Modifier.fillMaxWidth().testTag("ym_hero")) {
        YmSectionTitle(shelf.title, shelf.strapline)
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(start = 16.dp, end = if (items.size > 1) 48.dp else 16.dp),
            pageSpacing = 10.dp,
            key = { "hero${items[it].key}" },
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val item = items[page]
            Box(Modifier.graphicsLayer {
                if (!reduced) {
                    val offset = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                    val k = 1f - 0.05f * offset; scaleX = k; scaleY = k; alpha = 1f - 0.3f * offset
                }
            }) {
                when (item) {
                    is YmItem.Song -> YmHeroCard(item.title, item.artistLine, item.thumbnail, Modifier.ymWarm(item.videoId), onLong = { onMenu(item) }) { onSong(item) }
                    is YmItem.Collection -> YmHeroCard(item.title, item.subtitle, item.thumbnail, Modifier, onLong = null) { onOpen(item.browse) }
                    else -> Unit
                }
            }
        }
        if (items.size > 1) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(items.size) { i ->
                val sel = i == pager.currentPage
                val w by animateDpAsState(if (sel) 18.dp else 5.dp, YuMotion.move(reduced, 250), label = "ym_hero_dot")
                Box(Modifier.padding(horizontal = 2.5.dp).height(5.dp).width(w).clip(CircleShape)
                    .background(if (sel) p.accent else p.textPrimary.copy(alpha = 0.16f)))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YmHeroCard(title: String, subtitle: String, art: String?, extra: Modifier, onLong: (() -> Unit)?, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Box(
        Modifier.fillMaxWidth().height(184.dp).clip(yuRound(20)).background(p.surfaceContainerHigh)
            .then(extra)
            .combinedClickable(onLongClick = onLong, onClick = onClick)
            .a11yLabel(title, subtitle)
            .feedCard("ytmusic", "hero" + (art ?: title))
            .testTag("ym_hero_card"),
    ) {
        // The cover, wide and dimmed, behind the square cover and the words.
        PosterImage(art, emptyMap(), Modifier.fillMaxSize().graphicsLayer { alpha = 0.38f }, Icons.Default.Album)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.72f), 1f to Color.Black.copy(alpha = 0.30f))))
        Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(156.dp).clip(yuRound(14))) { PosterImage(art, emptyMap(), Modifier.fillMaxSize(), Icons.Default.Album) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) Text(subtitle, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.size(40.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, tr(R.string.play, "Play"), tint = OnAccent, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun YmSectionTitle(title: String, strapline: String?) {
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)) {
        if (!strapline.isNullOrBlank()) Text(strapline.uppercase(), color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title, color = TextPrimary, fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The shelf of Home shown as the hero: the first one of album, playlist or song cards (not Quick picks, not moods). */
internal fun ymHeroShelf(shelves: List<YmShelf>): Int = shelves.indexOfFirst { s ->
    s.style != YmShelf.Style.LIST && s.style != YmShelf.Style.GRID &&
        s.items.count { (it is YmItem.Collection || (it is YmItem.Song && !it.video)) && thumbOf(it) != null } >= 3
}

private fun thumbOf(i: YmItem): String? = when (i) { is YmItem.Song -> i.thumbnail; is YmItem.Collection -> i.thumbnail; else -> null }
