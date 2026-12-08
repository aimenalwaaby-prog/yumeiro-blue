/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.meta.ArtSize
import dev.asfakul.yumeiro.meta.MediaDetails
import dev.asfakul.yumeiro.online.telegram.TgTitle
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.screens.details.GlassCard
import dev.asfakul.yumeiro.ui.screens.details.rememberMediaDetails
import dev.asfakul.yumeiro.ui.screens.details.richOverviewItems
import dev.asfakul.yumeiro.ui.screens.details.richPeopleItems
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/**
 * r42 (owner: "in telegram, the banner is not looks clear … see how they show all the details and implement"):
 * the facts of a Telegram video, as Yumeiro reads them. Pure parts here; the banner ([TgArt]) and the details sheet
 * ([TgDetailsSheet]) below.
 */
object TgFacts {
    /** 122 → "2h 02m", 45 → "45m"; null for nothing. */
    fun runtime(min: Int?): String? = when {
        min == null || min <= 0 -> null
        min >= 60 -> String.format(java.util.Locale.ROOT, "%dh %02dm", min / 60, min % 60)
        else -> "${min}m"
    }

    /** The picture's height as people say it: 4K, 1080p, 720p … */
    fun quality(w: Int, h: Int): String? {
        val short = minOf(w, h).takeIf { it > 0 } ?: h.takeIf { it > 0 } ?: return null
        val long = maxOf(w, h)
        return when {
            short >= 2000 || long >= 3800 -> "4K"
            short >= 1000 || long >= 1900 -> "1080p"
            short >= 700 || long >= 1260 -> "720p"
            short >= 470 -> "480p"
            else -> "${short}p"
        }
    }

    /** 0–100 → "7.8"; null when there is no score. */
    fun score(d: MediaDetails?): String? = d?.score?.takeIf { it > 0 }?.let { String.format(java.util.Locale.ROOT, "%.1f", it / 10.0) }

    /** "S3 E4", "E12", or null for a film. */
    fun episode(g: TgTitle.Guess?): String? = when {
        g?.season != null && g.episode != null -> "S${g.season} E${g.episode}"
        g?.episode != null -> "E${g.episode}"
        g?.season != null -> "S${g.season}"
        else -> null
    }

    /**
     * The facts line under the banner's title: kind · year · two genres · episode · length · quality.
     * "Film · 2024 · Science Fiction, Adventure · 2h 46m · 4K"; a video nothing matched still says its length and quality.
     */
    fun line(kind: String, d: MediaDetails?, g: TgTitle.Guess?, v: TgVideo): String = listOfNotNull(
        kind,
        (d?.startYear ?: g?.year)?.toString(),
        d?.genres?.take(2)?.joinToString(", ")?.ifBlank { null },
        episode(g),
        runtime((v.durationSec / 60).takeIf { it > 0 } ?: d?.durationMin),
        quality(v.width, v.height),
    ).joinToString(" · ")

    /** The provider's name for the title (English first), with the episode for a series. */
    fun title(d: MediaDetails?, g: TgTitle.Guess?, fallback: String): String {
        val name = d?.titles?.english ?: d?.titles?.romaji ?: return fallback
        return episode(g)?.let { "$name · $it" } ?: name
    }

    /** "1.4 GB" style size, decimal units like Downloads. */
    fun size(bytes: Long): String? = if (bytes <= 0) null else dev.asfakul.yumeiro.sources.reading.ReadingDownloads.size(bytes)
}

/** What Yumeiro knows of [v]: its guessed title and, once matched, the provider's details (null until then). */
internal class TgKnown(val guess: TgTitle.Guess?, val details: MediaDetails?) {
    @Composable fun kindWord(): String = when {
        details?.kind == MediaDetails.Kind.SERIES || guess?.series == true -> tr(R.string.sf_kind_series, "Series")
        details != null -> tr(R.string.tg_kind_film, "Film")
        else -> tr(R.string.video, "Video")
    }
}

@Composable
internal fun rememberTgKnown(v: TgVideo): TgKnown {
    val guess = remember(v.chatId, v.messageId) { TgTitle.guess(v.name, v.caption) }
    val request = remember(v.chatId, v.messageId) { TgTitle.request(v) }
    return TgKnown(guess, rememberMediaDetails(request))
}

/** Telegram's inline preview (a few hundred bytes of JPEG) as a picture; null when the message has none. */
@Composable
private fun rememberMini(mini: String?): ImageBitmap? = remember(mini) {
    mini?.let { runCatching { Base64.decode(it, Base64.DEFAULT).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) }?.asImageBitmap() }.getOrNull() }
}

/**
 * The picture of a Telegram video, sharpest last: Telegram's inline preview blurred at once, its thumbnail, the
 * cover the poster chose, then (matched) the provider's backdrop at the size of the slot ([ArtSize]), crossfading in.
 * A small thumbnail is drawn over its own blurred, stretched copy instead of being blown up to the slot, so the
 * banner never shows a soft, pixelated picture edge to edge.
 */
@Composable
internal fun TgArt(
    v: TgVideo, details: MediaDetails?, widthPx: Int, smallFile: suspend (Int) -> String?,
    modifier: Modifier = Modifier, overlay: @Composable BoxScope.() -> Unit = {},
) {
    val ctx = LocalContext.current
    val mini = rememberMini(v.mini)
    val thumb by produceState<String?>(null, v.thumbFileId) { if (v.thumbFileId != 0) value = runCatching { smallFile(v.thumbFileId) }.getOrNull() }
    val cover by produceState<String?>(null, v.coverFileId) { if (v.coverFileId != 0) value = runCatching { smallFile(v.coverFileId) }.getOrNull() }
    val backdrop = remember(details?.backdrop, widthPx) { ArtSize.backdrop(details?.backdrop, widthPx) }
    val soft = Modifier.fillMaxSize().then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(18.dp) else Modifier)
    Box(modifier.testTag("tg_art"), contentAlignment = Alignment.Center) {
        mini?.let { Image(it, null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, modifier = soft.testTag("tg_art_mini")) }
        val local = cover ?: thumb
        if (local != null && backdrop == null) {
            val small = cover == null && v.thumbFileId != 0
            if (small) {
                // The thumbnail is ~320 px: a soft colour field behind, the picture itself kept at a size it holds.
                AsyncImage(java.io.File(local), null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, modifier = soft)
                AsyncImage(java.io.File(local), null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize().testTag("tg_art_thumb"))
            } else {
                AsyncImage(java.io.File(local), null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize().testTag("tg_art_cover"))
            }
        }
        if (backdrop != null) {
            // The Telegram picture stays under the backdrop while it loads, so nothing flashes empty.
            local?.let { AsyncImage(java.io.File(it), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            val req = remember(backdrop) { ImageRequest.Builder(ctx).data(backdrop).crossfade(320).build() }
            AsyncImage(req, null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize().testTag("tg_art_backdrop"))
        }
        overlay()
    }
}

/**
 * r42: a Telegram video's details, like a title page: the banner, the title and its facts, score, Watch now and
 * Download, this file (chat, name, quality, length, size, posted), then the provider's overview, genres, cast & crew
 * and more like this ([richOverviewItems] / [richPeopleItems], the same cards as every title page).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TgDetailsSheet(
    v: TgVideo, chatTitle: String, smallFile: suspend (Int) -> String?,
    onPlay: () -> Unit, onDownload: (() -> Unit)?, onDismiss: () -> Unit,
) {
    val p = LocalMtPalette.current
    val known = rememberTgKnown(v)
    val d = known.details
    val fallback = TgPlay.title(v, chatTitle)
    YuSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().testTag("tg_details"), contentPadding = PaddingValues(bottom = 24.dp)) {
            item("art") {
                TgArt(
                    v, d, 1280, smallFile,
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(p.surfaceContainer),
                ) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f))))
                }
            }
            item("head") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(chatTitle.ifBlank { tr(R.string.telegram, "Telegram") }.uppercase(), color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(TgFacts.title(d, known.guess, fallback), color = p.textPrimary, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Black,
                        maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("tg_details_title"))
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TgFacts.score(d)?.let { s ->
                            Icon(Icons.Rounded.Star, null, tint = Color(0xFFFFC94D), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(s, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("tg_details_score"))
                            Text("  ·  ", color = p.textTertiary, fontSize = 12.sp)
                        }
                        Text(TgFacts.line(known.kindWord(), d, known.guess, v), color = p.textSecondary, fontSize = 12.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("tg_details_facts"))
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onDismiss(); onPlay() }, shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("tg_details_play"),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp))
                            Text(tr(R.string.watch_now, "Watch now"), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                        }
                        onDownload?.let { dl ->
                            OutlinedButton(onClick = { onDismiss(); dl() }, shape = RoundedCornerShape(50), modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("tg_details_download")) {
                                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp), tint = p.textPrimary); Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.download, "Download"), color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                            }
                        }
                    }
                    // The provider's overview, else the post's own words.
                    val words = d?.synopsis ?: v.caption.trim().takeIf { it.length > 40 }
                    words?.let {
                        Spacer(Modifier.height(14.dp))
                        Text(it, color = p.textSecondary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 8, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("tg_details_overview"))
                    }
                }
            }
            item("file") {
                GlassCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("tg_details_file")) {
                    Text(tr(R.string.tg_this_file, "This file"), color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    val rows = listOfNotNull(
                        tr(R.string.chat, "Chat") to chatTitle.ifBlank { tr(R.string.telegram, "Telegram") },
                        v.name.takeIf { it.isNotBlank() }?.let { tr(R.string.tg_file_name, "File name") to it },
                        TgFacts.quality(v.width, v.height)?.let { q -> tr(R.string.quality, "Quality") to (if (v.width > 0 && v.height > 0) "$q · ${v.width}×${v.height}" else q) },
                        TgFacts.runtime((v.durationSec + 30) / 60)?.let { tr(R.string.tg_length, "Length") to it },
                        TgFacts.size(v.size)?.let { tr(R.string.size, "Size") to it },
                        v.date.takeIf { it > 0 }?.let {
                            tr(R.string.tg_posted, "Posted") to java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it * 1000))
                        },
                    )
                    rows.forEach { (k, value) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(k, color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.width(96.dp))
                            Text(value, color = p.textPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            d?.let { md ->
                richOverviewItems(md, null, showSynopsis = false, tag = "tgd")
                richPeopleItems(md, null, tag = "tgd")
            }
        }
    }
}

/** r42: which Telegram video's details are open (one at a time), set by a long press on a tile or the banner's Details. */
internal object TgDetailsHost {
    class Shown(val video: TgVideo, val chatTitle: String)
    val shown = androidx.compose.runtime.mutableStateOf<Shown?>(null)
    fun open(v: TgVideo, chatTitle: String) { shown.value = Shown(v, chatTitle) }
}

/** The open details sheet of [TgDetailsHost], for the Telegram page and a chat's videos. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TgDetailsHostSheet(s: dev.asfakul.yumeiro.online.telegram.td.TgSession, library: dev.asfakul.yumeiro.online.telegram.td.TgLibrary) {
    val ctx = LocalContext.current
    val open = TgDetailsHost.shown.value ?: return
    val v = open.video
    TgDetailsSheet(
        v, open.chatTitle, { library.smallFile(it) },
        onPlay = { TgPlay.play(ctx, s, v, open.chatTitle) },
        onDownload = if (v.fileId != 0) ({ TgPlay.download(ctx, s, v, open.chatTitle) }) else null,
        onDismiss = { TgDetailsHost.shown.value = null },
    )
}
