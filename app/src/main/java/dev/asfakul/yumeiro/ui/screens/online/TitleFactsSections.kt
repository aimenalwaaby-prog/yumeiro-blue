/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * META-1 (owner list 13): the About rows (release date, IMDb votes, country, language, director, writers, companies,
 * network), Production, Cast and Trailers of a title, each only when it has something. r31 §9 (group G): each is its
 * own tab on the extension title page (tags `online_detail_*`), so each is its own function.
 */
internal fun aboutRows(d: OnlineDetail, facts: TitleFacts.Facts): List<Pair<String, String>> =
    (dev.asfakul.yumeiro.online.meta.DetailFacts.rows(d) + TitleFacts.rows(facts, d.kind)).distinctBy { it.first }

/** All four, one after another (the movie-details check draws them on one list). */
internal fun LazyListScope.titleFactsItems(
    context: Context, d: OnlineDetail, facts: TitleFacts.Facts, tagPrefix: String, loading: Boolean = false,
    header: @Composable (title: String, trailing: String?) -> Unit,
) {
    aboutItems(d, facts, tagPrefix)
    productionItems(facts, tagPrefix, loading, header)
    castItems(facts, tagPrefix, header)
    trailerItems(context, d, facts, tagPrefix, header)
}

internal fun LazyListScope.aboutItems(d: OnlineDetail, facts: TitleFacts.Facts, tagPrefix: String) {
    // R28-47: the extension's own facts (status, next episode, other names, counts, ids) lead the card and show at once.
    val rows = aboutRows(d, facts)
    if (rows.isNotEmpty()) item(key = "about") {
        Column(
            Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp).fillMaxWidth().clip(yuRound(16))
                .background(TextPrimary.copy(alpha = 0.05f)).padding(horizontal = 14.dp, vertical = 10.dp).testTag("${tagPrefix}_about"),
        ) {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {}) {
                    Text(label, color = TextTertiary, fontSize = 12.sp, modifier = Modifier.width(118.dp).padding(end = 10.dp)) // a gap even when a label fills its column
                    Text(value, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

internal fun LazyListScope.productionItems(facts: TitleFacts.Facts, tagPrefix: String, loading: Boolean, header: @Composable (title: String, trailing: String?) -> Unit) {
    // R28-47 (owner: "add production house details if they exist"): studios and networks, logos when TMDB has them,
    // above the cast. While the free sources are still being read a placeholder holds the row's place.
    val production = TitleFacts.production(facts)
    if (production.isNotEmpty()) item(key = "production") {
        Column(Modifier.padding(bottom = 8.dp)) {
            header(tr(R.string.dt_production, "Production"), "${production.size}")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("${tagPrefix}_production"),
            ) {
                items(production, key = { (if (it.network) "n|" else "c|") + it.name }) { c -> StudioPlate(c, Modifier.testTag("${tagPrefix}_production_item")) }
            }
        }
    } else if (loading) item(key = "production_loading") {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("${tagPrefix}_facts_loading"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(3) { dev.asfakul.yumeiro.ui.components.SkeletonBlock(120.dp, 64.dp, shape = yuRound(14)) }
        }
    }
}

internal fun LazyListScope.castItems(facts: TitleFacts.Facts, tagPrefix: String, header: @Composable (title: String, trailing: String?) -> Unit) {
    if (facts.cast.isNotEmpty()) item(key = "cast") {
        Column(Modifier.padding(bottom = 8.dp)) {
            header(tr(R.string.cast, "Cast"), "${facts.cast.size}")
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.testTag("${tagPrefix}_cast"),
            ) {
                items(facts.cast, key = { it.name + "|" + it.role }) { c ->
                    Column(Modifier.width(76.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(64.dp).clip(CircleShape).background(TextPrimary.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                            Text(c.name.firstOrNull { it.isLetter() }?.uppercase() ?: "?", color = TextSecondary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            c.image?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                        }
                        Text(c.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
                        c.role?.let { Text(it, color = TextTertiary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, lineHeight = 13.sp) }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.trailerItems(context: Context, d: OnlineDetail, facts: TitleFacts.Facts, tagPrefix: String, header: @Composable (title: String, trailing: String?) -> Unit) {
    if (facts.trailers.isNotEmpty()) item(key = "trailers") {
        Column(Modifier.padding(bottom = 8.dp)) {
            header(if (facts.trailers.size == 1) tr(R.string.trailer, "Trailer") else tr(R.string.trailers, "Trailers"), null)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("${tagPrefix}_trailers"),
            ) {
                items(facts.trailers, key = { it.url }) { t ->
                    val yt = TitleFacts.youTubeId(t.url)
                    Column(Modifier.width(220.dp)) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(yuRound(12)).background(TextPrimary.copy(alpha = 0.08f))
                                .clickable(onClickLabel = tr(R.string.play_3, "Play %1\$s", t.name)) {
                                    // Trailers play in Yumeiro's own player (YouTube links go through the login-free extractor).
                                    dev.asfakul.yumeiro.stream.IncomingMedia.open(context, dev.asfakul.yumeiro.stream.StreamRequest(url = t.url, title = "${d.name} · ${t.name}"))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            yt?.let { AsyncImage(model = "https://i.ytimg.com/vi/$it/mqdefault.jpg", contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                            }
                        }
                        Text(t.name, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

/** One production company or network: its logo on a light plate (TMDB logos are dark), else its name. */
@Composable
private fun StudioPlate(c: TitleFacts.Studio, modifier: Modifier = Modifier) {
    Column(modifier.width(128.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(yuRound(14))
                .background(if (c.logo != null) Color(0xFFF2F2F2) else TextPrimary.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (c.logo != null) dev.asfakul.yumeiro.ui.components.AdaptiveLogo(c.logo, c.name, Modifier.fillMaxSize(), surface = Color(0xFFF2F2F2), inset = 4.dp)
            else Text(c.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, lineHeight = 15.sp)
        }
        Text(
            if (c.logo != null) c.name else if (c.network) tr(R.string.dt_network, "Network") else tr(R.string.dt_studio, "Studio"),
            color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
