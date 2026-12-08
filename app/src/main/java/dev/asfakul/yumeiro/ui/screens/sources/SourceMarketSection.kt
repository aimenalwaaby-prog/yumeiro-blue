/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceMarket
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.launch

private const val PAGE = 8
/** r37: file names that only say "this is the list"; other names (e.g. vf-no-anime) are shown next to the repository. */
private val LIST_FILES = setOf("manifest", "repo", "mega_repo", "plugins", "plugins.min", "index", "index.min", "modules", "sources")

/** Shared "Discover" block: loads the market, offers search and sort, and keeps the market's own errors quiet. */
@Composable
private fun MarketFrame(
    title: String,
    hint: String,
    tag: String,
    startExpanded: Boolean,
    content: @Composable (catalog: SourceMarket.Catalog, query: String, expanded: Boolean) -> Unit,
    controls: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by SourceMarket.state.collectAsState()
    var expanded by rememberSaveable(tag) { mutableStateOf(startExpanded) }
    var query by rememberSaveable(tag + "_q") { mutableStateOf("") }
    var searchOpen by rememberSaveable(tag + "_s") { mutableStateOf(false) }
    LaunchedEffect(Unit) { SourceMarket.load(context.applicationContext) }

    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // GROUP C: the catalog search is a magnifier next to Show / Hide; the slim field opens on demand.
        dev.asfakul.yumeiro.ui.components.YuSectionHeader(title, hint) {
            if (expanded && state is SourceMarket.State.Ready) dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
            }, tag + "_search_open", tr(R.string.search_2, "Search %1\$s", title))
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) tr(R.string.hide, "Hide") else tr(R.string.show, "Show"), color = SpotifyGreen) }
        }
        if (!expanded) return@Column
        when (val s = state) {
            is SourceMarket.State.Ready -> {
                dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, { query = it }, tr(R.string.name_language_or_source, "Name, language or source"), tag + "_search", horizontalPadding = 0.dp)
                controls()
                content(s.catalog, query, expanded)
                Text(stringResource(R.string.listed_automatically_from_github_and_public),
                    color = TextTertiary, fontSize = 11.sp)
            }
            is SourceMarket.State.Error -> {
                Text(s.message, color = TextTertiary, fontSize = 12.sp)
                TextButton(onClick = { scope.launch { SourceMarket.load(context.applicationContext, force = true) } }) { Text(stringResource(R.string.retry), color = SpotifyGreen) }
            }
            else -> Text(stringResource(R.string.loading_the_market), color = TextTertiary, fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepoMarket(
    kind: SourceMarket.Kind,
    label: String,
    isAdded: (String) -> Boolean,
    startExpanded: Boolean,
    onAdd: (String) -> Unit,
) {
    val adult by OnlineSettings.adult.collectAsState()
    var sort by rememberSaveable(kind.key + "_sort") { mutableStateOf(SourceMarket.Sort.TOP) }
    var limit by remember(kind) { mutableIntStateOf(PAGE) }
    var format by rememberSaveable(kind.key + "_format") { mutableStateOf("") }
    val market by SourceMarket.state.collectAsState()
    val formats = remember(market, kind) { (market as? SourceMarket.State.Ready)?.catalog?.repos?.get(kind)?.let(SourceMarket::formatsOf).orEmpty() }
    MarketFrame(
        title = tr(R.string.discover, "Discover"),
        hint = tr(R.string.repositories_found_on_github_ranked_by, "%1\$s repositories found on GitHub, ranked by stars, updates and size", label),
        tag = "market_${kind.key}",
        startExpanded = startExpanded,
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceMarket.Sort.entries.forEach { s ->
                    FilterChip(selected = s == sort, onClick = { sort = s; limit = PAGE }, label = { Text(s.label) },
                        modifier = Modifier.testTag("market_sort_${s.name.lowercase()}"))
                }
                // r37: script / novel markets mix formats; one chip per format narrows the list.
                if (formats.size > 1) formats.forEach { f ->
                    FilterChip(selected = format == f, onClick = { format = if (format == f) "" else f; limit = PAGE },
                        label = { Text(SourceMarket.formatLabel(f)) }, modifier = Modifier.testTag("market_format_$f"))
                }
            }
        },
        content = { catalog, query, _ ->
            val list = SourceMarket.filterRepos(catalog.repos[kind].orEmpty(), query, sort, adult).filter { format.isEmpty() || it.format == format }
            if (list.isEmpty()) Text(stringResource(R.string.nothing_matches), color = TextTertiary, fontSize = 12.sp)
            list.take(limit).forEach { r ->
                val added = isAdded(r.url)
                val n = r.count + if (adult) r.nsfw else 0
                val meta = buildString {
                    append("★ ").append(r.stars).append(" · ").append(SourceMarket.ago(r.updated)).append(" · ")
                    append(n).append(if (n == 1) " extension" else " extensions")
                    if (r.langs.isNotEmpty()) append(" · ").append(r.langs.take(4).joinToString(", ") { it.uppercase() })
                    if (r.sample.isNotEmpty()) append("\n").append(r.sample.take(4).joinToString(", "))
                }
                // Mangayomi repos publish separate manga and anime indexes; tell them apart.
                val title = when {
                    kind == SourceMarket.Kind.MANGAYOMI -> r.name + if (r.url.endsWith("anime_index.json")) tr(R.string.anime, " · Anime") else tr(R.string.manga_2, " · Manga")
                    r.format.isNotBlank() -> r.name + " · " + SourceMarket.formatLabel(r.format) + r.url.substringAfterLast('/').removeSuffix(".json").takeIf { it !in LIST_FILES }?.let { " ($it)" }.orEmpty()
                    else -> r.name
                }
                HubCard(title, meta, badge = r.owner.takeIf { it.isNotBlank() }) {
                    TextButton(onClick = { onAdd(r.url) }, enabled = !added) { Text(if (added) tr(R.string.added, "Added") else tr(R.string.add, "Add"), color = if (added) TextTertiary else SpotifyGreen) }
                }
            }
            if (list.size > limit) TextButton(onClick = { limit += PAGE * 2 }) { Text(stringResource(R.string.show_more, list.size - limit), color = SpotifyGreen) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddonMarket(isAdded: (String) -> Boolean, startExpanded: Boolean, onAdd: (String) -> Unit) {
    val adult by OnlineSettings.adult.collectAsState()
    var sort by rememberSaveable { mutableStateOf(SourceMarket.AddonSort.FEATURED) }
    var type by rememberSaveable { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(PAGE) }
    MarketFrame(
        title = tr(R.string.discover, "Discover"),
        hint = tr(R.string.add_ons_from_stremios_official_and, "Add-ons from Stremio's official and community catalogs, each one checked"),
        tag = "market_stremio",
        startExpanded = startExpanded,
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceMarket.AddonSort.entries.forEach { s ->
                    FilterChip(selected = s == sort, onClick = { sort = s; limit = PAGE }, label = { Text(s.label) })
                }
                listOf("movie", "series", "anime", "tv").forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = if (type == t) "" else t; limit = PAGE },
                        label = { Text(t.replaceFirstChar { it.uppercase() }) })
                }
            }
        },
        content = { catalog, query, _ ->
            val list = SourceMarket.filterAddons(catalog.addons, query, sort, adult)
                .filter { type.isEmpty() || it.types.any { t -> t.equals(type, true) } }
            if (list.isEmpty()) Text(stringResource(R.string.nothing_matches), color = TextTertiary, fontSize = 12.sp)
            list.take(limit).forEach { a ->
                val added = isAdded(a.url)
                val meta = buildString {
                    if (a.version.isNotBlank()) append("v").append(a.version).append(" · ")
                    append(a.types.joinToString()).append(" · ").append(a.resources.joinToString(" · "))
                    if (a.description.isNotBlank()) append("\n").append(a.description)
                }
                HubCard(a.name, meta, badge = if (a.featured) tr(R.string.featured, "Featured") else null) {
                    TextButton(onClick = { onAdd(a.url) }, enabled = !added) { Text(if (added) tr(R.string.added, "Added") else tr(R.string.add, "Add"), color = if (added) TextTertiary else SpotifyGreen) }
                }
            }
            if (list.size > limit) TextButton(onClick = { limit += PAGE * 2 }) { Text(stringResource(R.string.show_more, list.size - limit), color = SpotifyGreen) }
        },
    )
}
