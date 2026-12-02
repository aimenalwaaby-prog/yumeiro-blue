/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.meta.TitleRelations
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/** r31 §9 (group G): the tabs under a title's short details, in the owner's order. */
internal enum class DetailTab(val id: String) {
    EPISODES("episodes"), DETAILS("details"), RELATIONS("relations"), CAST("cast"), PRODUCTION("production"), TRAILER("trailer");

    companion object {
        /** The tabs that have something to show, in order (a tab with nothing is not drawn). */
        fun available(episodes: Boolean, details: Boolean, relations: Boolean, cast: Boolean, production: Boolean, trailer: Boolean): List<DetailTab> =
            listOfNotNull(EPISODES.takeIf { episodes }, DETAILS.takeIf { details }, RELATIONS.takeIf { relations },
                CAST.takeIf { cast }, PRODUCTION.takeIf { production }, TRAILER.takeIf { trailer })

        /** The picked tab when it is still there, else the first one. */
        fun pick(picked: String?, available: List<DetailTab>): DetailTab? = available.firstOrNull { it.id == picked } ?: available.firstOrNull()
    }
}

/** r31 §9: five episodes first, then "Show more (total)" adds ten at a time. */
internal object EpisodeWindow {
    const val FIRST = 5
    const val STEP = 10
    fun shown(limit: Int, total: Int): Int = limit.coerceAtMost(total)
    fun more(limit: Int, total: Int): Int = (limit + STEP).coerceAtMost(total)
    fun hasMore(limit: Int, total: Int): Boolean = limit < total
}

@Composable
internal fun DetailTabLabel(t: DetailTab, trailers: Int): String = when (t) {
    DetailTab.EPISODES -> tr(R.string.ds_tab_audio_season, "Audio and Season")
    DetailTab.DETAILS -> tr(R.string.details, "Details")
    DetailTab.RELATIONS -> tr(R.string.ds_relations, "Relations")
    DetailTab.CAST -> tr(R.string.cast, "Cast")
    DetailTab.PRODUCTION -> tr(R.string.dt_production, "Production")
    DetailTab.TRAILER -> if (trailers > 1) tr(R.string.trailers, "Trailers") else tr(R.string.trailer, "Trailer")
}

/** The tab strip: pills that scroll sideways on a narrow phone; the picked one is filled (TalkBack: "selected"). */
@Composable
internal fun DetailTabRow(tabs: List<DetailTab>, selected: DetailTab?, trailers: Int, onSelect: (DetailTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_detail_tabs"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { t -> PillTab(DetailTabLabel(t, trailers), t == selected, "online_tab_${t.id}") { onSelect(t) } }
    }
}

/** One pill tab (title page and watch page share it). */
@Composable
internal fun PillTab(label: String, on: Boolean, tag: String, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val bg by animateColorAsState(if (on) p.accent else p.glass, tween(if (reduced) 0 else 180), label = "pill_tab")
    Box(
        Modifier.heightIn(min = 44.dp).clip(yuRound(18)).background(bg)
            .border(1.dp, if (on) Color.Transparent else p.accent.copy(alpha = 0.22f), yuRound(18))
            .clickable(role = Role.Tab, onClick = onClick).semantics { this.selected = on }
            .padding(horizontal = 16.dp, vertical = 10.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) p.onAccent else p.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** r31 §10: the tabs under the player. Details is the default; the three-dot More sits after them. */
internal enum class WatchTab(val id: String) {
    DETAILS("details"), SUBTITLES("subtitles"), RATE("rate");
    companion object {
        /** Rate only when the title can be rated (not live, not adult). */
        fun available(canRate: Boolean): List<WatchTab> = entries.filter { it != RATE || canRate }
        fun pick(saved: String?, canRate: Boolean): WatchTab = available(canRate).firstOrNull { it.id == saved } ?: DETAILS
    }
}

/** r31 §10: the watch page lists 12 episodes, then "Load more" adds 12; the playing one is always in view. */
internal object WatchEpisodeWindow {
    const val STEP = 12
    fun first(playing: Int): Int = ((playing / STEP) + 1) * STEP
    fun shown(limit: Int, total: Int): Int = limit.coerceAtMost(total)
    fun more(limit: Int, total: Int): Int = (limit + STEP).coerceAtMost(total)
    fun hasMore(limit: Int, total: Int): Boolean = limit < total
}

/** A dropdown button (Season or Audio): the current pick, a menu of all. */
@Composable
internal fun DetailDropdown(label: String, current: String, options: List<String>, selectedIndex: Int, tag: String, modifier: Modifier = Modifier, optionTag: (Int) -> String = { "${tag}_option" }, onPick: (Int) -> Unit) {
    val p = LocalMtPalette.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.heightIn(min = 44.dp).clip(yuRound(14)).background(p.glass).border(1.dp, p.accent.copy(alpha = 0.22f), yuRound(14))
                .clickable(role = Role.DropdownList, onClickLabel = label) { open = true }.padding(start = 12.dp, end = 6.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(label, color = p.textTertiary, fontSize = 10.sp, maxLines = 1)
                Text(current, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ArrowDropDown, null, tint = p.textSecondary)
        }
        dev.asfakul.yumeiro.ui.components.YuMenu(open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(o, fontWeight = if (i == selectedIndex) FontWeight.Bold else FontWeight.Normal, color = if (i == selectedIndex) p.accent else p.textPrimary) },
                    onClick = { open = false; onPick(i) },
                    modifier = Modifier.testTag(optionTag(i)).semantics { this.selected = i == selectedIndex },
                )
            }
        }
    }
}

/** What a relation is, in words ("Sequel", "Adaptation" …). */
@Composable
internal fun relationLabel(kind: String): String = when (kind) {
    "SEQUEL" -> tr(R.string.rel_sequel, "Sequel")
    "PREQUEL" -> tr(R.string.rel_prequel, "Prequel")
    "SIDE_STORY" -> tr(R.string.rel_side_story, "Side story")
    "SPIN_OFF" -> tr(R.string.rel_spin_off, "Spin-off")
    "ADAPTATION" -> tr(R.string.rel_adaptation, "Adaptation")
    "SOURCE" -> tr(R.string.rel_source, "Source")
    "ALTERNATIVE" -> tr(R.string.rel_alternative, "Alternative")
    "SUMMARY" -> tr(R.string.rel_summary, "Summary")
    "PARENT" -> tr(R.string.rel_parent, "Main story")
    else -> tr(R.string.rel_other, "Related")
}

/** The Relations tab: covers with what each one is to this title; a tap opens it in the installed sources. */
@Composable
internal fun RelationsRow(list: List<TitleRelations.Relation>, onOpen: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)?) {
    val p = LocalMtPalette.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("online_detail_relations"),
    ) {
        items(list, key = { it.rec.key }) { r ->
            Column(
                Modifier.width(112.dp).clip(yuRound(14)).clickable(enabled = onOpen != null) { onOpen?.invoke(r.rec) }
                    .semantics(mergeDescendants = true) {}.testTag("online_relation"),
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(yuRound(14)).background(p.glass)) {
                    Text(r.rec.title.take(1).uppercase(), color = p.textTertiary, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
                    r.rec.cover?.let { coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    Text(
                        relationLabel(r.kind), color = p.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(yuRound(8)).background(p.accent).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.size(6.dp))
                Text(r.rec.title, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                val sub = listOfNotNull(r.format?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }, r.rec.year?.toString()).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = p.textTertiary, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}
