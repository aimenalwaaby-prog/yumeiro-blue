/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

/**
 * r44 (message 17, manga 2a): the source's own filters (genres, status, sort, ...) as the extension defines them.
 * The sheet edits a fresh copy; Apply hands it to the source and browses with it (no search words needed), Reset
 * goes back to the source's defaults.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SourceFilterSheet(provider: MangaProvider, onApply: () -> Unit, onDismiss: () -> Unit) {
    val list = remember(provider.id) { provider.sourceFilters() ?: FilterList() }
    // Filter states are plain fields the source owns; a change bumps this so the rows read them again.
    var tick by remember { mutableIntStateOf(0) }
    val bump: () -> Unit = { tick++ }
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("source_filter_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(tr(R.string.sfx_title, "%1\$s filters", provider.name), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(tr(R.string.sfx_sub, "The source's own filters. Apply lists its titles with them, with or without search words."), color = TextTertiary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                itemsIndexed(list.list, key = { i, f -> "$i:${f.name}" }) { i, f -> FilterRow(f, tick, bump, "sfx_$i") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { provider.useFilters(null); onApply() }, modifier = Modifier.weight(1f).testTag("source_filter_reset")) {
                    Text(tr(R.string.reset, "Reset"))
                }
                Button(onClick = { provider.useFilters(list); onApply() }, modifier = Modifier.weight(1f).testTag("source_filter_apply"),
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) { Text(tr(R.string.sfx_apply, "Apply")) }
            }
        }
    }
}

@Composable
private fun FilterRow(f: Filter<*>, tick: Int, bump: () -> Unit, tag: String) {
    if (tick < 0) return
    when (f) {
        is Filter.Header -> Text(f.name, color = TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        is Filter.Separator -> HorizontalDivider(Modifier.padding(vertical = 6.dp), color = TextTertiary.copy(alpha = 0.25f))
        is Filter.CheckBox -> Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { f.state = !f.state; bump() }.testTag(tag), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(f.state, { f.state = it; bump() }, colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = OnAccent))
            Text(f.name, color = TextPrimary, fontSize = 14.sp)
        }
        is Filter.TriState -> {
            // Off -> include -> exclude, each with its own icon (never colour alone).
            val p = LocalMtPalette.current
            Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { f.state = (f.state + 1) % 3; bump() }.padding(vertical = 10.dp, horizontal = 12.dp).testTag(tag),
                verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint, word) = when (f.state) {
                    Filter.TriState.STATE_INCLUDE -> Triple(Icons.Default.CheckBox, SpotifyGreen, tr(R.string.sfx_include, "Include"))
                    Filter.TriState.STATE_EXCLUDE -> Triple(Icons.Default.Block, p.danger, tr(R.string.sfx_exclude, "Exclude"))
                    else -> Triple(Icons.Default.CheckBoxOutlineBlank, TextTertiary, tr(R.string.sfx_any, "Any"))
                }
                Icon(icon, word, tint = tint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.size(14.dp))
                Text(f.name, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (f.state != Filter.TriState.STATE_IGNORE) Text(word, color = tint, fontSize = 12.sp)
            }
        }
        is Filter.Text -> OutlinedTextField(f.state, { f.state = it.take(200); bump() }, label = { Text(f.name) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(tag))
        is Filter.Select<*> -> {
            var open by remember { mutableStateOf(false) }
            val values = f.values.map { it.toString() }
            Box {
                Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { open = true }.padding(vertical = 10.dp, horizontal = 12.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(values.getOrNull(f.state).orEmpty(), color = SpotifyGreen, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).testTag("${tag}_value"))
                    Icon(Icons.Default.ExpandMore, null, tint = TextTertiary)
                }
                DropdownMenu(open, { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
                    values.forEachIndexed { i, v ->
                        DropdownMenuItem(text = { Text(v, color = if (i == f.state) SpotifyGreen else TextPrimary) }, onClick = { f.state = i; open = false; bump() },
                            modifier = Modifier.testTag("${tag}_opt_$i"))
                    }
                }
            }
        }
        is Filter.Sort -> Expandable(f.name, tag, f.state?.let { s -> f.values.getOrNull(s.index) }) {
            f.values.forEachIndexed { i, v ->
                val sel = f.state?.index == i
                Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable {
                    f.state = Filter.Sort.Selection(i, if (sel) !(f.state?.ascending ?: false) else (f.state?.ascending ?: false)); bump()
                }.padding(vertical = 10.dp, horizontal = 12.dp).testTag("${tag}_opt_$i"), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        if (sel) Icon(if (f.state?.ascending == true) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                            if (f.state?.ascending == true) tr(R.string.sfx_asc, "Ascending") else tr(R.string.sfx_desc, "Descending"), tint = SpotifyGreen)
                    }
                    Spacer(Modifier.size(14.dp))
                    Text(v, color = if (sel) SpotifyGreen else TextPrimary, fontSize = 14.sp)
                }
            }
        }
        is Filter.Group<*> -> {
            val kids = f.state.filterIsInstance<Filter<*>>()
            Expandable(f.name, tag, null) { kids.forEachIndexed { i, k -> FilterRow(k, tick, bump, "${tag}_$i") } }
        }
    }
}

@Composable
private fun Expandable(title: String, tag: String, value: String?, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { open = !open }.padding(vertical = 10.dp, horizontal = 12.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (value != null) Text(value, color = SpotifyGreen, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 6.dp))
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = TextTertiary)
        }
        if (open) Column(Modifier.padding(start = 8.dp)) { content() }
    }
}
