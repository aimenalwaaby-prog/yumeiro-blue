/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.stream

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.PlaylistMarket
import dev.asfakul.yumeiro.stream.PlaylistStore
import dev.asfakul.yumeiro.stream.StreamPlaylist
import dev.asfakul.yumeiro.stream.StreamRepository
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.SkeletonRow
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Route slug for the temporary (unsaved) list opened from a URL, an M3U file or another app. */
const val OPENED_PLAYLIST_SLUG = "opened"

private sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data object NotFound : LoadState
    /** [network]: a download failed (the connection hint applies); false for the store itself. */
    data class Failed(val message: String, val network: Boolean = true) : LoadState
}

/**
 * One playlist on its own page (`stream/playlist/{slug}`): channel search, group filter,
 * pull-to-refresh, edit / export / delete, auto-update and market update status. Shows a skeleton
 * while loading, a not-found page for unknown slugs and an error page with retry when a download
 * fails without a cached copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    slug: String,
    onBack: () -> Unit,
    onOpenMarket: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val isOpened = slug == OPENED_PLAYLIST_SLUG
    val playlists by PlaylistStore.playlists.collectAsState()
    val repoChannels by StreamRepository.playlist.collectAsState()
    val repoId by StreamRepository.playlistId.collectAsState()
    val repoName by StreamRepository.playlistName.collectAsState()
    val market by PlaylistMarket.state.collectAsState()
    var storeReady by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<LoadState>(LoadState.Loading) }
    var refreshing by remember { mutableStateOf(false) }
    var query by rememberSaveable(slug) { mutableStateOf("") }
    var searchOpen by rememberSaveable(slug) { mutableStateOf(false) }
    var groupSheet by rememberSaveable(slug) { mutableStateOf(false) }
    var group by rememberSaveable(slug) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var addTarget by remember { mutableStateOf<StreamRequest?>(null) }
    var editChannel by remember { mutableStateOf<Pair<Int, StreamRequest>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("playlist:" + slug)

    val playlist: StreamPlaylist? = if (isOpened) null else playlists.firstOrNull { it.id == slug }
    val showing = if (isOpened) repoId == null else repoId == slug
    val channels = if (showing) repoChannels else emptyList()
    val title = if (isOpened) repoName ?: tr(R.string.opened_list, "Opened list") else playlist?.name ?: tr(R.string.playlist, "Playlist")
    val editable = playlist?.isLocal == true
    val marketEntry = (market as? PlaylistMarket.State.Ready)?.catalog?.entries?.firstOrNull { it.id == playlist?.marketId }
    val updateAvailable = playlist != null && marketEntry?.sha256 != null && marketEntry.sha256 != playlist.marketSha

    fun msg(text: String) = AppMessages.show(context, text)
    fun fail(text: String) = AppMessages.error(context, text)
    fun launchSafe(onError: (String) -> Unit = ::fail, block: suspend () -> Unit) = scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(dev.asfakul.yumeiro.online.OnlineErrors.friendly(e, tr(R.string.something_went_wrong_try_again, "Something went wrong. Try again."))) }
    }

    // R16 (G7): a failed start showed "not found" instead of the reason (and no Retry for it).
    var storeError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try { PlaylistStore.init(app) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            storeError = dev.asfakul.yumeiro.online.OnlineErrors.friendly(e, tr(R.string.couldnt_open_your_playlists_try_again, "Couldn't open your playlists. Try again."))
        }
        storeReady = true
    }

    // Load channels when the page opens (or on Retry). Cached lists appear instantly.
    LaunchedEffect(slug, storeReady, attempt) {
        if (!storeReady) return@LaunchedEffect
        if (storeError != null && attempt > 0) storeError = try { PlaylistStore.init(app); null }
            catch (e: CancellationException) { throw e } catch (e: Exception) { dev.asfakul.yumeiro.online.OnlineErrors.friendly(e, tr(R.string.couldnt_open_your_playlists_try_again, "Couldn't open your playlists. Try again.")) }
        storeError?.let { state = LoadState.Failed(it, network = false); return@LaunchedEffect }
        if (isOpened) { state = if (repoId == null && repoChannels.isNotEmpty()) LoadState.Ready else LoadState.NotFound; return@LaunchedEffect }
        val p = PlaylistStore.get(slug) ?: run { state = LoadState.NotFound; return@LaunchedEffect }
        if (!p.enabled) { state = LoadState.Ready; return@LaunchedEffect }
        if (repoId == slug && repoChannels.isNotEmpty() && attempt == 0) { state = LoadState.Ready; return@LaunchedEffect }
        state = LoadState.Loading
        state = try {
            val list = PlaylistStore.channels(app, slug)
            StreamRepository.setPlaylist(p.name, list, p.id)
            group = null
            LoadState.Ready
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            LoadState.Failed(PlaylistMarket.friendlyError(e))
        }
    }
    // Deleted while open (e.g. from another screen): show not-found instead of stale content.
    // G7 LT-2: a failed store start loads the defaults in memory, so this playlist is missing from the
    // list; that is the store error (shown with Retry), not a deletion.
    LaunchedEffect(playlist == null, storeReady, storeError) { if (storeReady && storeError == null && !isOpened && playlist == null && state != LoadState.Loading) state = LoadState.NotFound }

    fun refresh(marketSha: String? = null) {
        val p = playlist ?: return
        if (p.isLocal || refreshing) { refreshing = false; return }
        refreshing = true
        launchSafe(onError = { fail("${p.name}: $it") }) {
            try {
                if (marketSha != null) PlaylistStore.refresh(app, p.id, marketSha) else PlaylistStore.refresh(app, p.id)
                val list = PlaylistStore.channels(app, p.id)
                StreamRepository.setPlaylist(p.name, list, p.id)
                state = LoadState.Ready
                AppMessages.success(context, "${p.name} updated · ${list.size} streams")
            } finally { refreshing = false }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) launchSafe {
            val n = if (playlist != null) PlaylistStore.export(app, playlist.id, uri)
            else { PlaylistStore.exportChannels(app, repoName, channels, uri); channels.size }
            AppMessages.success(context, tr(R.string.exported_streams, "Exported %1\$s streams", n))
        }
    }

    val groups = remember(channels) { channels.mapNotNull { it.group?.trim()?.ifBlank { null } }.distinct().sortedBy { it.lowercase() } }
    val visible = remember(channels, query, group) {
        val q = query.trim()
        channels.withIndex().filter { (_, c) ->
            (group == null || c.group?.trim() == group) &&
                (q.isEmpty() || c.displayTitle.contains(q, true) || c.group?.contains(q, true) == true)
        }
    }
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 12 } }

    Box(modifier.fillMaxSize().testTag("playlist_detail_screen")) {
        Column(Modifier.fillMaxSize()) {
            SubPageHeader(
                title = title,
                subtitle = when {
                    state == LoadState.Loading -> tr(R.string.loading_2, "Loading…")
                    playlist != null -> listOfNotNull(playlist.category, "${if (showing) channels.size else playlist.channelCount} streams",
                        if (playlist.isLocal) "on this device" else relativeTime(playlist.lastUpdated)).joinToString(" · ")
                    isOpened && channels.isNotEmpty() -> "${channels.size} streams · not saved"
                    else -> null
                },
                onBack = onBack,
            ) {
                if (playlist != null && !playlist.isLocal && state != LoadState.NotFound) {
                    IconButton(onClick = { refresh() }, enabled = !refreshing, modifier = Modifier.testTag("detail_refresh")) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.refresh), tint = TextSecondary)
                    }
                }
                if (state != LoadState.NotFound) Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("detail_menu")) { Icon(Icons.Default.MoreVert, stringResource(R.string.playlist_options), tint = TextSecondary) }
                    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = DarkSurface) {
                        if (isOpened && channels.isNotEmpty()) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                            text = { Text(stringResource(R.string.save_as_playlist)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                            modifier = Modifier.testTag("channels_save"),
                            onClick = {
                                menu = false
                                launchSafe {
                                    val p = PlaylistStore.createLocal(app, repoName ?: tr(R.string.imported_playlist, "Imported playlist"), channels)
                                    StreamRepository.setPlaylist(p.name, channels, p.id)
                                    AppMessages.success(context, tr(R.string.saved_as, "Saved as %1\$s", p.name))
                                }
                            },
                        )
                        if (playlist != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.edit)) }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; editing = true })
                        if (channels.isNotEmpty() || playlist != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                            text = { Text(stringResource(R.string.export_as_m3u)) }, leadingIcon = { Icon(Icons.Default.FileDownload, null) },
                            onClick = { menu = false; runCatching { exportLauncher.launch(fileNameFor(title)) }.onFailure { fail(tr(R.string.no_app_available_to_save_files, "No app available to save files")) } },
                        )
                        if (playlist != null && playlist.enabled) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                            text = { Text(stringResource(R.string.disable)) }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) },
                            onClick = { menu = false; launchSafe { PlaylistStore.setEnabled(app, playlist.id, false); StreamRepository.setPlaylist(null, emptyList()); onBack() } },
                        )
                        if (isOpened) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                            text = { Text(stringResource(R.string.close_list)) }, leadingIcon = { Icon(Icons.Default.Close, null) },
                            onClick = { menu = false; StreamRepository.setPlaylist(null, emptyList()); onBack() },
                        )
                        if (playlist != null) {
                            HorizontalDivider()
                            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; deleting = true }, modifier = Modifier.testTag("detail_delete"),
                            )
                        }
                    }
                }
            }

            when (val s = state) {
                LoadState.NotFound -> StateMessage(
                    icon = Icons.Default.SearchOff,
                    title = if (isOpened) tr(R.string.no_list_is_open, "No list is open") else tr(R.string.playlist_not_found, "Playlist not found"),
                    message = if (isOpened) tr(R.string.open_a_playlist_link_or_an, "Open a playlist link or an M3U file from Videos → Live TV.") else tr(R.string.it_may_have_been_deleted_or, "It may have been deleted or renamed. Your other playlists are still in Videos → Live TV."),
                    primary = tr(R.string.back_to_stream, "Back to Stream") to onBack,
                    secondary = tr(R.string.browse_playlist_market, "Browse playlist market") to onOpenMarket,
                    testTag = "playlist_not_found",
                )
                LoadState.Loading -> Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("playlist_loading"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonBlock(null, 52.dp, shape = yuRound(16))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(4) { SkeletonBlock(64.dp, 30.dp, shape = RoundedCornerShape(50)) } }
                    repeat(7) { SkeletonRow() }
                }
                is LoadState.Failed -> StateMessage(
                    icon = Icons.Default.CloudOff, tint = MaterialTheme.colorScheme.error,
                    title = tr(R.string.couldnt_load_2, "Couldn't load %1\$s", playlist?.name ?: "this playlist"),
                    message = if (s.network) "${s.message}. Check your connection; the mirror and the original source were both tried."
                        else "${s.message}. Your saved playlists are not changed.",
                    primary = tr(R.string.retry, "Retry") to { attempt++ },
                    secondary = tr(R.string.back, "Back") to onBack,
                    testTag = "playlist_error",
                )
                LoadState.Ready -> PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = { if (playlist != null && !playlist.isLocal) refresh() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().testTag("playlist_channels"),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (playlist != null) item(key = "info") {
                            PlaylistInfoCard(
                                playlist = playlist, updateAvailable = updateAvailable, refreshing = refreshing,
                                onAutoUpdate = { on -> launchSafe { PlaylistStore.setAutoUpdate(app, playlist.id, on); msg(if (on) tr(R.string.auto_update_on, "Auto-update on") else tr(R.string.auto_update_off_update_manually, "Auto-update off — update manually")) } },
                                onUpdate = { refresh(marketEntry?.sha256) },
                                onEnable = { launchSafe { PlaylistStore.setEnabled(app, playlist.id, true); attempt++ } },
                            )
                        }
                        if (playlist?.enabled != false && channels.isNotEmpty()) {
                            item(key = "filter") {
                                // GROUP C: search and the group filter are icons; field and sheet open on demand.
                                Column {
                                    dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.streams_2, "%1\$s streams", channels.size), group?.let { tr(R.string.group_2, "Group: %1\$s", it) }) {
                                        dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                                            if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
                                        }, "channel_search_open", tr(R.string.search_streams, "Search streams"))
                                        if (groups.size > 1) dev.asfakul.yumeiro.ui.components.FilterIconButton(if (group != null) 1 else 0, { groupSheet = true }, "channel_group_filter", tr(R.string.groups, "Groups"))
                                    }
                                    dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, { query = it }, tr(R.string.search_streams_2, "Search %1\$s streams", channels.size), "channel_search", horizontalPadding = 0.dp)
                                }
                                if (groupSheet) dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = { groupSheet = false }, onReset = { group = null }, resultCount = null, tag = "channel_group_sheet") {
                                    dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.group, "Group")) {
                                        dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.all, "All"), group == null, { group = null }, testTag = "channel_group_all")
                                        groups.forEach { g -> dev.asfakul.yumeiro.ui.components.FilterPill(g, group == g, { group = if (group == g) null else g }, testTag = "channel_group_$g") }
                                    }
                                }
                            }
                        }
                        when {
                            playlist?.enabled == false -> Unit
                            channels.isEmpty() -> item(key = "empty") {
                                StateMessage(
                                    icon = Icons.Default.LiveTv, title = if (editable) tr(R.string.no_streams_yet, "No streams yet") else tr(R.string.this_playlist_is_empty, "This playlist is empty"),
                                    message = if (editable) tr(R.string.save_streams_here_from_videos_live, "Save streams here from Videos → Live TV or from any other playlist.") else tr(R.string.the_source_has_no_channels_right, "The source has no channels right now. Pull down to try again later."),
                                    primary = if (editable) null else tr(R.string.refresh, "Refresh") to { refresh() },
                                    testTag = "playlist_empty",
                                )
                            }
                            visible.isEmpty() -> item(key = "no_match") {
                                StateMessage(
                                    icon = Icons.Default.SearchOff, title = tr(R.string.no_matching_streams, "No matching streams"),
                                    message = tr(R.string.nothing_matches_3, "Nothing matches \"%1\$s\"%2\$s.", query.trim(), group?.let { " in $it" } ?: ""),
                                    primary = tr(R.string.dw_clear_filters, "Clear filters") to { query = ""; group = null }, testTag = "playlist_no_match",
                                )
                            }
                            else -> itemsIndexed(visible, key = { _, v -> "ch_${v.index}" }, contentType = { _, _ -> "channel" }) { _, v ->
                                val (index, ch) = v
                                StreamRow(
                                    ch, subtitle = ch.group ?: ch.resolvedFormat().label,
                                    onClick = { runCatching { IncomingMedia.open(context, ch, recent = IncomingMedia.Recent.LIVE) }.onFailure { fail(tr(R.string.cant_play_this_stream, "Can't play this stream. %1\$s", dev.asfakul.yumeiro.online.OnlineErrors.friendly(it, "Try another channel."))) } },
                                    onAdd = if (editable) null else ({ addTarget = ch }),
                                    onEditIcon = if (editable) ({ editChannel = index to ch }) else null,
                                    onDelete = if (editable) ({
                                        val id = playlist!!.id
                                        launchSafe {
                                            val next = PlaylistStore.removeChannel(app, id, index)
                                            StreamRepository.setPlaylist(playlist.name, next, id)
                                            AppMessages.show(context, "Removed ${ch.displayTitle}", actionLabel = tr(R.string.hx_undo, "Undo"), action = {
                                                launchSafe { val restored = PlaylistStore.addChannels(app, id, listOf(ch)); StreamRepository.setPlaylist(playlist.name, restored, id) }
                                            })
                                        }
                                    }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showScrollTop && state == LoadState.Ready) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = SpotifyGreen, contentColor = OnAccent,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 28.dp).testTag("scroll_top"),
            ) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.back_to_top)) }
        }
    }

    if (editing && playlist != null) {
        PlaylistEditDialog(
            playlist = playlist, remote = !playlist.isLocal, onDismiss = { editing = false },
            onSave = { name, u ->
                PlaylistStore.update(app, playlist.id, name, u)
                val updated = PlaylistStore.get(playlist.id)
                if (updated != null && updated.url != playlist.url) StreamRepository.setPlaylist(updated.name, PlaylistStore.channels(app, playlist.id, forceRefresh = true), playlist.id)
                else StreamRepository.setPlaylist(name.ifBlank { playlist.name }, StreamRepository.playlist.value, playlist.id)
            },
        )
    }
    if (deleting && playlist != null) {
        ConfirmDeleteDialog(playlist, onDismiss = { deleting = false }) {
            deleting = false
            StreamRepository.setPlaylist(null, emptyList())
            launchSafe { PlaylistStore.delete(app, playlist.id); AppMessages.show(context, tr(R.string.deleted, "Deleted %1\$s", playlist.name)); onBack() }
        }
    }
    addTarget?.let { item ->
        AddToPlaylistDialog(
            item = item, localPlaylists = playlists.filter { it.isLocal },
            onDismiss = { addTarget = null },
            onPick = { p -> addTarget = null; launchSafe { PlaylistStore.addChannels(app, p.id, listOf(item.copy(title = item.displayTitle))); AppMessages.success(context, tr(R.string.saved_to_2, "Saved to %1\$s", p.name)) } },
            onCreate = { name -> addTarget = null; launchSafe { val p = PlaylistStore.createLocal(app, name, listOf(item.copy(title = item.displayTitle))); AppMessages.success(context, tr(R.string.saved_to_2, "Saved to %1\$s", p.name)) } },
        )
    }
    editChannel?.let { (index, item) ->
        ChannelEditDialog(item, onDismiss = { editChannel = null }) { updated ->
            editChannel = null
            val p = playlist ?: return@ChannelEditDialog
            launchSafe { val next = PlaylistStore.updateChannel(app, p.id, index, updated); StreamRepository.setPlaylist(p.name, next, p.id) }
        }
    }
}

@Composable
private fun PlaylistInfoCard(
    playlist: StreamPlaylist,
    updateAvailable: Boolean,
    refreshing: Boolean,
    onAutoUpdate: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onEnable: () -> Unit,
) {
    Surface(shape = yuRound(20), color = GlassFill, modifier = Modifier.fillMaxWidth().testTag("playlist_info")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            playlist.description?.let { Text(it, color = TextSecondary, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            val origin = when {
                playlist.isLocal -> tr(R.string.your_playlist_stored_on_this_device, "Your playlist · stored on this device")
                playlist.isMarket -> tr(R.string.from_the_playlist_market, "From the playlist market") + (playlist.repo?.let { " · $it" } ?: "")
                playlist.isDefault -> tr(R.string.default_playlist_synced_every_3_days, "Default playlist · synced every 3 days")
                else -> tr(R.string.added_from_a_link, "Added from a link")
            }
            Text(origin, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            playlist.lastError?.let { Text(stringResource(R.string.last_update_failed, it), color = MaterialTheme.colorScheme.error, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (!playlist.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.this_playlist_is_disabled), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(
                        stringResource(R.string.enable), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(SpotifyGreen).clickable(onClick = onEnable)
                            .padding(horizontal = 14.dp, vertical = 6.dp).testTag("detail_enable"),
                    )
                }
            }
            if (!playlist.isLocal) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.auto_update), color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            if (playlist.autoUpdate) (if (playlist.isMarket) tr(R.string.installs_new_versions_automatically, "Installs new versions automatically") else tr(R.string.refreshes_when_older_than_2_hours, "Refreshes when older than 2 hours"))
                            else tr(R.string.only_when_you_tap_refresh_update, "Only when you tap Refresh / Update"),
                            color = TextTertiary, fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = playlist.autoUpdate, onCheckedChange = onAutoUpdate,
                        colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(),
                        modifier = Modifier.testTag("detail_auto_update"),
                    )
                }
            }
            if (updateAvailable) {
                Row(
                    Modifier.fillMaxWidth().clip(yuRound(14)).background(SpotifyGreen.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.a_newer_version_is_available), color = TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (refreshing) tr(R.string.updating, "Updating…") else tr(R.string.update, "Update"), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(SpotifyGreen)
                            .clickable(enabled = !refreshing, onClick = onUpdate)
                            .padding(horizontal = 14.dp, vertical = 6.dp).testTag("detail_update"),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(2.dp))
}
