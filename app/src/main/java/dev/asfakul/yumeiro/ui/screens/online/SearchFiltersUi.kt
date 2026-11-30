/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.search.CatalogueSearch
import dev.asfakul.yumeiro.online.search.SearchFilters
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.sheetDragHandle
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * R28 item 42: the search filters, kept per profile ("online" prefs of the profile, like the search history), and
 * read off the main thread once. [current] is what every lane uses; NativeFilters.current follows it.
 */
internal object SearchFilterStore {
    private const val KEY = "search_filters_v1"
    var current by mutableStateOf(SearchFilters())
    private var loadedFor: String? = null
    private fun prefsName(c: Context) = dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, "online")
    suspend fun load(c: Context) {
        val name = withContext(Dispatchers.IO) { prefsName(c) }
        if (loadedFor == name) return
        loadedFor = name
        val raw = withContext(Dispatchers.IO) { c.getSharedPreferences(name, Context.MODE_PRIVATE).getString(KEY, null) }
        set(c, SearchFilters.decode(raw), save = false)
    }
    fun set(c: Context, f: SearchFilters, save: Boolean = true) {
        val clean = f.cleaned()
        current = clean
        dev.asfakul.yumeiro.online.search.NativeFilters.current = clean
        if (save) c.getSharedPreferences(prefsName(c), Context.MODE_PRIVATE).edit().putString(KEY, clean.encode()).apply()
    }
    /** Tests only. */
    internal fun resetForTest() { loadedFor = null; current = SearchFilters(); dev.asfakul.yumeiro.online.search.NativeFilters.current = SearchFilters() }
}

@Composable
internal fun sortLabel(s: SearchFilters.Sort): String = when (s) {
    SearchFilters.Sort.BEST -> stringResource(R.string.sf_sort_best)
    SearchFilters.Sort.POPULAR -> stringResource(R.string.sf_sort_popular)
    SearchFilters.Sort.TOP_RATED -> stringResource(R.string.sf_sort_top)
    SearchFilters.Sort.NEWEST -> stringResource(R.string.sf_sort_newest)
    SearchFilters.Sort.OLDEST -> stringResource(R.string.sf_sort_oldest)
    SearchFilters.Sort.TRENDING -> stringResource(R.string.sf_sort_trending)
    SearchFilters.Sort.A_Z -> stringResource(R.string.sf_sort_az)
    SearchFilters.Sort.Z_A -> stringResource(R.string.sf_sort_za)
}

@Composable
private fun kindLabel(k: SearchFilters.Kind): String = when (k) {
    SearchFilters.Kind.ALL -> stringResource(R.string.sf_kind_all)
    SearchFilters.Kind.ANIME -> stringResource(R.string.sf_kind_anime)
    SearchFilters.Kind.MOVIE -> stringResource(R.string.sf_kind_movie)
    SearchFilters.Kind.SERIES -> stringResource(R.string.sf_kind_series)
}

@Composable
private fun statusLabel(s: SearchFilters.Status): String = when (s) {
    SearchFilters.Status.AIRING -> stringResource(R.string.sf_status_airing)
    SearchFilters.Status.FINISHED -> stringResource(R.string.sf_status_finished)
    SearchFilters.Status.UPCOMING -> stringResource(R.string.sf_status_upcoming)
    SearchFilters.Status.CANCELLED -> stringResource(R.string.sf_status_cancelled)
    SearchFilters.Status.HIATUS -> stringResource(R.string.sf_status_hiatus)
}

@Composable
private fun formatLabel(f: SearchFilters.Format): String = when (f) {
    SearchFilters.Format.TV -> stringResource(R.string.sf_format_tv)
    SearchFilters.Format.MOVIE -> stringResource(R.string.sf_format_movie)
    SearchFilters.Format.OVA -> "OVA"
    SearchFilters.Format.ONA -> "ONA"
    SearchFilters.Format.SPECIAL -> stringResource(R.string.sf_format_special)
    SearchFilters.Format.SHORT -> stringResource(R.string.sf_format_short)
    SearchFilters.Format.MUSIC -> stringResource(R.string.sf_format_music)
    SearchFilters.Format.DOCUMENTARY -> stringResource(R.string.sf_format_documentary)
}

@Composable
private fun seasonLabel(s: SearchFilters.Season): String = when (s) {
    SearchFilters.Season.WINTER -> stringResource(R.string.sf_season_winter)
    SearchFilters.Season.SPRING -> stringResource(R.string.sf_season_spring)
    SearchFilters.Season.SUMMER -> stringResource(R.string.sf_season_summer)
    SearchFilters.Season.FALL -> stringResource(R.string.sf_season_fall)
}

/** Episode spans offered (min, max); null = open. */
internal val EPISODE_CHOICES: List<Pair<Int?, Int?>> = listOf(1 to 1, 2 to 12, 13 to 26, 27 to 100, 101 to null)

/** The sheet. Phones: a bottom sheet; TV: the same sheet, every chip is a focusable button (D-pad walks the rows). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SearchFiltersSheet(current: SearchFilters, extensions: List<String>, onDismiss: () -> Unit, onApply: (SearchFilters) -> Unit, mangaOnly: Boolean = false) {
    var d by remember { mutableStateOf(current) }
    val region = remember { Discover.region() }
    val services by produceState(Discover.providerMemory[region], region) {
        if (mangaOnly) { value = emptyList(); return@produceState }
        if (value == null) runCatching { dev.asfakul.yumeiro.sources.hub.HubDiscover.providersNear(region) }.getOrNull()
            ?.let { (r, list) -> Discover.providerMemory[region] = list; Discover.providerRegion[region] = r; value = list }
        if (value == null) value = emptyList()
    }
    // R28-42: opened fully, so every group can be reached by scrolling (half-open, the lower chips sat below the screen edge).
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = sheetDragHandle(), modifier = Modifier.testTag("sf_sheet")) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 8.dp).testTag("sf_sheet_list")) {
                Text(stringResource(R.string.filters), color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (mangaOnly) Text(stringResource(R.string.sf_manga_note), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).testTag("sf_manga_note"))
                Group(stringResource(R.string.sf_sort), if (mangaOnly) null else if (d.sort == SearchFilters.Sort.POPULAR || d.sort == SearchFilters.Sort.TRENDING) stringResource(R.string.sf_sort_note) else null) {
                    SearchFilters.Sort.entries.filter { !mangaOnly || it != SearchFilters.Sort.OLDEST }.forEach { s -> Chip(sortLabel(s), d.sort == s, sortTag(s)) { d = d.copy(sort = s) } }
                }
                if (!mangaOnly) Group(stringResource(R.string.sf_kind), null) {
                    SearchFilters.Kind.entries.forEach { k -> Chip(kindLabel(k), d.kind == k, "sf_kind_${k.name.lowercase()}") { d = d.copy(kind = k) } }
                }
                Group(stringResource(R.string.sf_status), null) {
                    // Manga sources take one status (a single choice there).
                    SearchFilters.Status.entries.forEach { s -> Chip(statusLabel(s), s in d.statuses, "sf_status_${s.name.lowercase()}") {
                        d = d.copy(statuses = if (mangaOnly) (if (s in d.statuses) emptySet() else setOf(s)) else d.statuses.toggle(s)) } }
                }
                if (!mangaOnly) Group(stringResource(R.string.dw_released), null) {
                    yearChoices().forEach { (a, b) ->
                        val on = d.yearFrom == a && d.yearTo == b
                        Chip(yearsLabel(a, b), on, "sf_year_${a ?: 0}_${b ?: 0}") { d = if (on) d.copy(yearFrom = null, yearTo = null) else d.copy(yearFrom = a, yearTo = b) }
                    }
                }
                if (!mangaOnly) Group(stringResource(R.string.sf_season), stringResource(R.string.sf_season_hint)) {
                    SearchFilters.Season.entries.forEach { s -> Chip(seasonLabel(s), d.season == s, "sf_season_${s.name.lowercase()}") { d = d.copy(season = if (d.season == s) null else s) } }
                }
                if (!mangaOnly) Group(stringResource(R.string.dw_score), stringResource(R.string.sf_score_hint)) {
                    (5..9).forEach { r -> Chip(stringResource(R.string.dw_score_plus, r), d.minScore == r, "sf_score_$r") { d = d.copy(minScore = if (d.minScore == r) null else r) } }
                }
                if (!mangaOnly) Group(stringResource(R.string.sf_format), null) {
                    SearchFilters.Format.entries.forEach { f -> Chip(formatLabel(f), f in d.formats, "sf_format_${f.name.lowercase()}") { d = d.copy(formats = d.formats.toggle(f)) } }
                }
                if (!mangaOnly) Group(stringResource(R.string.sf_episodes), null) {
                    EPISODE_CHOICES.forEach { (a, b) ->
                        val on = d.episodesMin == a && d.episodesMax == b
                        val label = when { b == null -> stringResource(R.string.dw_score_plus, a ?: 0); a == b -> "$a"; else -> stringResource(R.string.sf_range, a ?: 0, b) }
                        Chip(label, on, "sf_eps_${a ?: 0}_${b ?: 0}") { d = if (on) d.copy(episodesMin = null, episodesMax = null) else d.copy(episodesMin = a, episodesMax = b) }
                    }
                }
                Group(stringResource(R.string.dw_genres), stringResource(R.string.sf_genres_hint)) {
                    SearchFilters.GENRES.forEach { g -> Chip(g, g in d.genres, "sf_genre_${g.lowercase().replace(' ', '_')}") { d = d.copy(genres = d.genres.toggle(g)) } }
                }
                if (!mangaOnly) Group(stringResource(R.string.dw_streaming_on), stringResource(R.string.sf_services_hint, countryName(Discover.providerRegion[region] ?: region))) {
                    val list = services
                    when {
                        list == null -> Text("…", color = TextTertiary)
                        list.isEmpty() -> Text(stringResource(R.string.dw_no_services_country), color = TextTertiary, fontSize = 12.sp)
                        else -> list.take(24).forEach { p -> Chip(p.name, p.id in d.services, "sf_service_${p.id}") { d = d.copy(services = d.services.toggle(p.id)) } }
                    }
                }
                if (!mangaOnly && extensions.size > 1) Group(stringResource(R.string.sf_extensions), stringResource(R.string.sf_extensions_hint)) {
                    extensions.forEach { n -> Chip(n, n in d.extensions, "sf_ext_$n") { d = d.copy(extensions = d.extensions.toggle(n)) } }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { d = SearchFilters(showUnknown = d.showUnknown) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sf_reset")) { Text(stringResource(R.string.dw_reset)) }
                val n = d.cleaned().count
                Button(onClick = { onApply(d) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sf_apply"),
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)) {
                    Text(if (n > 0) stringResource(R.string.dw_show_results_n, n) else stringResource(R.string.dw_show_results))
                }
            }
        }
    }
}

private fun <T> Set<T>.toggle(v: T): Set<T> = if (v in this) this - v else this + v

/** Stable test tags for the sort chips (sf_sort_top, sf_sort_az, ...), not tied to the enum names. */
internal fun sortTag(s: SearchFilters.Sort): String = "sf_sort_" + when (s) {
    SearchFilters.Sort.TOP_RATED -> "top"
    SearchFilters.Sort.A_Z -> "az"
    SearchFilters.Sort.Z_A -> "za"
    else -> s.name.lowercase()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(title: String, hint: String?, content: @Composable FlowRowScope.() -> Unit) {
    Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp))
    if (hint != null) Text(hint, color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

@Composable
private fun Chip(label: String, on: Boolean, tag: String, onClick: () -> Unit) {
    FilterChip(selected = on, onClick = onClick, label = { Text(label, fontSize = 12.sp, maxLines = 1) }, modifier = Modifier.testTag(tag))
}

/** The line under the search field while filters are on: what is set, and Clear. */
@Composable
internal fun ActiveFiltersBar(f: SearchFilters, onOpen: () -> Unit, onClear: () -> Unit) {
    if (!f.active) return
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("sf_active")) {
        item { OnlineChip(stringResource(R.string.sf_filters_n, f.count), true, onOpen, Modifier.testTag("sf_active_open")) }
        if (f.sort != SearchFilters.Sort.BEST) item { OnlineChip(sortLabel(f.sort), true, onOpen) }
        if (f.kind != SearchFilters.Kind.ALL) item { OnlineChip(kindLabel(f.kind), true, onOpen) }
        items(f.statuses.toList(), key = { "st" + it.name }) { OnlineChip(statusLabel(it), true, onOpen) }
        if (f.yearFrom != null || f.yearTo != null) item { OnlineChip(yearsLabel(f.yearFrom, f.yearTo), true, onOpen) }
        f.minScore?.let { item { OnlineChip(stringResource(R.string.dw_score_plus, it), true, onOpen) } }
        items(f.genres.sorted(), key = { "g$it" }) { OnlineChip(it, true, onOpen) }
        item { TextButton(onClick = onClear, modifier = Modifier.testTag("sf_clear")) { Text(stringResource(R.string.sf_clear), color = SpotifyGreen) } }
    }
}

/** "N results don't say" + one tap to show or hide them. */
@Composable
internal fun UnknownNote(unknown: Int, showing: Boolean, onToggle: () -> Unit) {
    if (unknown == 0 && !showing) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).testTag("sf_unknown")) {
        Text(if (showing) stringResource(R.string.sf_unknown_shown) else stringResource(R.string.sf_unknown, unknown), color = TextTertiary, fontSize = 11.sp,
            modifier = Modifier.weight(1f).padding(top = 12.dp))
        TextButton(onClick = onToggle, modifier = Modifier.testTag("sf_unknown_toggle")) {
            Text(if (showing) stringResource(R.string.sf_unknown_hide) else stringResource(R.string.sf_unknown_show), color = SpotifyGreen, fontSize = 12.sp)
        }
    }
}

internal sealed interface CatalogueState {
    data object Off : CatalogueState
    data object Loading : CatalogueState
    data class Done(val r: CatalogueSearch.Result) : CatalogueState
}

@Composable
internal fun rememberCatalogue(words: String, f: SearchFilters): CatalogueState {
    val state by produceState<CatalogueState>(CatalogueState.Off, words, f) {
        if (!f.active) { value = CatalogueState.Off; return@produceState }
        value = CatalogueState.Loading
        kotlinx.coroutines.delay(250) // a burst of chip taps asks once
        value = CatalogueState.Done(CatalogueSearch.run(words, f, Discover.region()))
    }
    return state
}

@Composable
private fun skipText(s: CatalogueSearch.Skip): String = when (s) {
    CatalogueSearch.Skip.ANIME_SERVICES -> stringResource(R.string.sf_skip_anime_services)
    CatalogueSearch.Skip.TMDB_ANIME_ONLY -> stringResource(R.string.sf_skip_tmdb_anime)
    CatalogueSearch.Skip.TMDB_SERVICES_WITH_WORDS -> stringResource(R.string.sf_skip_tmdb_services_words)
    CatalogueSearch.Skip.TMDB_SERIES_STATUS -> stringResource(R.string.sf_skip_tmdb_series_status)
}

/** Opening a catalogue hit: TMDB titles open their page; anime is looked up there, else searched in the extensions. */
@Composable
private fun rememberOpen(onOpenTitle: (OnlineItem) -> Unit, onSearchWords: (String) -> Unit): (CatalogueSearch.Hit) -> Unit {
    val scope = rememberCoroutineScope()
    return { h ->
        scope.launch {
            val item = CatalogueSearch.openable(h)
            if (item != null) { OnlineRepository.previews[item.key] = item; onOpenTitle(item) } else onSearchWords(h.item.name)
        }
    }
}

/** The catalogue results as one row above the extension results (words typed). */
@Composable
internal fun CatalogueRow(state: CatalogueState, onOpenTitle: (OnlineItem) -> Unit, onSearchWords: (String) -> Unit, posterWidth: androidx.compose.ui.unit.Dp = 116.dp, collapsible: Boolean = false) {
    val open = rememberOpen(onOpenTitle, onSearchWords)
    when (state) {
        CatalogueState.Off -> return
        CatalogueState.Loading -> Text(stringResource(R.string.sf_catalogue_loading), color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, top = 6.dp).testTag("sf_catalogue_loading"))
        is CatalogueState.Done -> {
            val r = state.r
            if (r.hits.isEmpty() && r.failed.isEmpty()) return
            // On a short screen (TV) the row starts folded into its header so the source results get the room;
            // the header says how many catalogue matches there are and opens them with a tap or OK.
            var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!collapsible) }
            Column(Modifier.fillMaxWidth().testTag("sf_catalogue")) {
                val head = stringResource(R.string.sf_catalogue) + if (collapsible) " · ${r.hits.size}" else ""
                if (collapsible) Row(Modifier.clickable { open = !open }.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp).testTag("sf_catalogue_toggle"),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(head, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    androidx.compose.material3.Icon(if (open) androidx.compose.material.icons.Icons.Default.ExpandLess else androidx.compose.material.icons.Icons.Default.ExpandMore,
                        contentDescription = null, tint = TextSecondary, modifier = Modifier.padding(start = 4.dp))
                }
                else Text(head, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                CatalogueNotes(r)
                if (open) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(r.hits, key = { it.item.key }) { h ->
                        PosterCard(h.item, onClick = { open(h) }, modifier = Modifier.width(posterWidth).testTag("sf_catalogue_hit"), showSource = false, actions = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogueNotes(r: CatalogueSearch.Result) {
    val failed = r.failed.map { if (it == CatalogueSearch.From.ANILIST) "AniList" else "Yumeiro Cloud" }
    if (failed.isNotEmpty()) Text(stringResource(R.string.sf_failed, failed.joinToString(", ")), color = WarnColor, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("sf_catalogue_failed"))
    r.skipped.forEach { Text(skipText(it), color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("sf_catalogue_skip_${it.name.lowercase()}")) }
}

/** No words, filters on: browse the catalogues by filters (a grid). */
@Composable
internal fun CatalogueBrowse(state: CatalogueState, onOpenTitle: (OnlineItem) -> Unit, onSearchWords: (String) -> Unit, onOpenFilters: () -> Unit) {
    val open = rememberOpen(onOpenTitle, onSearchWords)
    when (state) {
        CatalogueState.Off -> return
        CatalogueState.Loading -> PosterGridSkeleton(rows = 3)
        is CatalogueState.Done -> {
            val r = state.r
            if (r.hits.isEmpty()) {
                Column(Modifier.fillMaxWidth()) {
                    CatalogueNotes(r)
                    StateMessage(Icons.Default.SearchOff, stringResource(R.string.sf_none), stringResource(R.string.sf_none_hint),
                        primary = stringResource(R.string.filters) to onOpenFilters, testTag = "sf_browse_empty")
                }
                return
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns()), contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize().testTag("sf_browse"),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text(stringResource(R.string.sf_browse_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.sf_catalogue_hint), color = TextSecondary, fontSize = 12.sp)
                        CatalogueNotes(r)
                    }
                }
                items(r.hits, key = { it.item.key }) { h ->
                    PosterCard(h.item, onClick = { open(h) }, modifier = Modifier.fillMaxWidth().testTag("sf_browse_hit"), showSource = false, actions = false)
                }
            }
        }
    }
}
