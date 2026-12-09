/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.music

import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.data.model.Album
import dev.asfakul.yumeiro.data.model.Artist
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.MusicFolder
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.data.model.TrackSort
import dev.asfakul.yumeiro.ui.components.BatchActionBar
import dev.asfakul.yumeiro.ui.components.EmptyMediaView
import dev.asfakul.yumeiro.ui.components.PermissionPromptCard
import dev.asfakul.yumeiro.ui.components.TrackItemRow
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.DarkOutlineVariant
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceVariant
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_MUSICSCREEN_1 = Regex("^/storage/emulated/\\d+/?")
private val RX_MUSICSCREEN_2 = Regex("^/storage/([0-9A-F]{4}-[0-9A-F]{4})/?")

@Composable
fun MusicScreen(
    tracks: List<AudioTrack>,
    albums: List<Album>,
    artists: List<Artist>,
    folders: List<MusicFolder>,
    stats: StorageStats,
    currentPlayingTrack: AudioTrack?,
    isPlaying: Boolean,
    activeTab: Int,
    currentSort: TrackSort,
    isSelectionMode: Boolean,
    selectedTrackIds: Set<String>,
    onTabChange: (Int) -> Unit,
    onSortChange: (TrackSort) -> Unit,
    onTrackClick: (AudioTrack, List<AudioTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    outsideFavorites: List<AudioTrack> = emptyList(),
    onTrackOptionsClick: (AudioTrack) -> Unit,
    onToggleSelectionMode: (String?) -> Unit,
    onToggleTrackSelection: (String) -> Unit,
    onSelectAll: (List<AudioTrack>) -> Unit,
    onClearSelection: () -> Unit,
    onPlaySelected: () -> Unit,
    onAddSelectedToQueue: () -> Unit,
    onAddSelectedToFavorites: () -> Unit,
    onAddSelectedToPlaylist: () -> Unit,
    onRescanClick: () -> Unit,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
    /** G6-SP1: music (audio) permission; null = not read yet. */
    audioAccess: Boolean? = null,
) {
    val tabs = listOf(tr(R.string.tracks, "Tracks"), tr(R.string.albums, "Albums"), tr(R.string.artists, "Artists"), tr(R.string.folders, "Folders"), tr(R.string.favorites, "Favorites"))
    val noAudioAccess = audioAccess == false
    var showSortMenu by remember { mutableStateOf(false) }

    var expandedAlbumId by remember { mutableStateOf<Long?>(null) }
    var expandedArtistName by remember { mutableStateOf<String?>(null) }
    var expandedFolderPath by remember { mutableStateOf<String?>(null) }

    val favoriteTracks = remember(tracks, outsideFavorites) { tracks.filter { it.isFavorite } + outsideFavorites }
    val currentTrackList = if (activeTab == 4) favoriteTracks else tracks

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("music_screen_root")
            // r33 item 28: swipe left / right switches tabs.
            .tabSwipe(activeTab, tabs.size, onTabChange, enabled = true)
    ) {
        // Tab Row
        PillTabRow(tabs = tabs, selectedIndex = activeTab, onSelect = onTabChange, tagPrefix = "music_tab")

        // Permission banner if needed
        // G6-SP1: shown whenever music access is off. Before, it needed a "permanently denied" flag
        // no caller set, so a user who denied music access only saw "No audio files… Rescan".
        if (noAudioAccess || (!stats.hasStoragePermission && stats.permissionPermanentlyDenied)) {
            PermissionPromptCard(
                onRequestPermission = onRequestPermission,
                modifier = Modifier.padding(16.dp)
            )
        }

        // Header controls for Tracks & Favorites
        if (activeTab == 0 || activeTab == 4) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tracksLabel(currentTrackList.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Multi-select Toggle Button
                    IconButton(
                        onClick = { onToggleSelectionMode(null) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isSelectionMode) Icons.Default.CheckCircle else Icons.Default.SelectAll,
                            contentDescription = tr(R.string.select_mode, "Select mode"),
                            tint = if (isSelectionMode) SpotifyGreen else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Sort Button & Menu
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(yuRound(12))
                                .background(GlassFill)
                                .clickable { showSortMenu = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("track_sort_dropdown_button"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.sort_options),
                                tint = SpotifyGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            val sortLabel = when (currentSort) {
                                TrackSort.TITLE_ASC -> tr(R.string.a_to_z, "A to Z")
                                TrackSort.TITLE_DESC -> tr(R.string.z_to_a, "Z to A")
                                TrackSort.RECENTLY_ADDED -> tr(R.string.recently_added, "Recently added")
                                TrackSort.DURATION -> tr(R.string.duration, "Duration")
                                TrackSort.ARTIST -> tr(R.string.artist, "Artist")
                                TrackSort.ALBUM -> tr(R.string.album, "Album")
                            }
                            Text(
                                text = sortLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        dev.asfakul.yumeiro.ui.components.YuMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            modifier = Modifier.background(DarkSurfaceContainerHigh)
                        ) {
                            TrackSort.values().forEach { sortOption ->
                                val label = when (sortOption) {
                                    TrackSort.TITLE_ASC -> tr(R.string.title_a_to_z, "Title (A to Z)")
                                    TrackSort.TITLE_DESC -> tr(R.string.title_z_to_a, "Title (Z to A)")
                                    TrackSort.RECENTLY_ADDED -> tr(R.string.recently_added, "Recently added")
                                    TrackSort.DURATION -> tr(R.string.duration, "Duration")
                                    TrackSort.ARTIST -> tr(R.string.artist, "Artist")
                                    TrackSort.ALBUM -> tr(R.string.album, "Album")
                                }
                                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                                    text = {
                                        Text(
                                            text = label,
                                            color = if (sortOption == currentSort) SpotifyGreen else TextPrimary
                                        )
                                    },
                                    onClick = {
                                        onSortChange(sortOption)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Shuffle All
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(SpotifyGreen)
                            .clickable {
                                if (currentTrackList.isNotEmpty()) {
                                    val randomTrack = currentTrackList.random()
                                    onTrackClick(randomTrack, currentTrackList.shuffled())
                                }
                            }
                            .testTag("music_shuffle_all_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = stringResource(R.string.shuffle_all),
                            tint = OnAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Batch Action Bar when Selection Mode is Active
        AnimatedVisibility(visible = isSelectionMode) {
            BatchActionBar(
                selectedCount = selectedTrackIds.size,
                onPlayAll = onPlaySelected,
                onAddToQueue = onAddSelectedToQueue,
                onAddToFavorites = onAddSelectedToFavorites,
                onAddToPlaylist = onAddSelectedToPlaylist,
                onCancel = onClearSelection,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // Tab Content
        when (activeTab) {
            0, 4 -> {
                // Tracks or Favorites Tab
                if (currentTrackList.isEmpty() && noAudioAccess && activeTab == 0) {
                    // The access card above says what to do; "place files and Rescan" would mislead.
                    Spacer(Modifier.weight(1f))
                } else if (currentTrackList.isEmpty()) {
                    EmptyMediaView(
                        title = if (activeTab == 4) tr(R.string.no_favorite_songs_yet, "No favorite songs yet") else tr(R.string.no_audio_files_detected, "No audio files detected"),
                        subtitle = if (activeTab == 4) tr(R.string.tap_the_heart_icon_on_any, "Tap the heart icon on any song to add it to your favorites.")
                        else tr(R.string.place_mp3_flac_m4a_ogg_or, "Place MP3, FLAC, M4A, OGG, or WAV files in local storage and tap Rescan."),
                        buttonText = if (activeTab == 4) tr(R.string.browse_songs, "Browse songs") else tr(R.string.scan_storage, "Scan storage"),
                        onButtonClick = if (activeTab == 4) { { onTabChange(0) } } else onRescanClick,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("music_tracks_" + activeTab),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("music_tracks_list"),
                        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 4.dp)),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(currentTrackList, key = { "t_${it.id}" }) { track ->
                            TrackItemRow(
                                track = track,
                                isSelected = currentPlayingTrack?.id == track.id,
                                onTrackClick = { onTrackClick(track, currentTrackList) },
                                onToggleFavorite = { onToggleFavorite(track.id) },
                                onLongClick = {
                                    onToggleSelectionMode(track.id)
                                },
                                onMoreOptionsClick = {
                                    onTrackOptionsClick(track)
                                },
                                isSelectionMode = isSelectionMode,
                                isChecked = selectedTrackIds.contains(track.id),
                                onCheckedChange = { onToggleTrackSelection(track.id) }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(110.dp)) }
                    }
                }
            }

            1 -> {
                // Albums Tab
                if (albums.isEmpty()) {
                    EmptyMediaView(
                        title = tr(R.string.no_albums_found, "No albums found"),
                        subtitle = tr(R.string.albums_appear_here_once_songs_are, "Albums appear here once songs are on this phone."),
                        buttonText = tr(R.string.scan_again, "Scan again"),
                        onButtonClick = onRescanClick,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("music_albums"),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("albums_list"),
                        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(albums, key = { "al_${it.id}_${it.name}" }) { album ->
                            val isExpanded = expandedAlbumId == album.id
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(yuRound(20))
                                    .clickable {
                                        expandedAlbumId = if (isExpanded) null else album.id
                                    }
                                    .testTag("album_card_${album.id}"),
                                shape = yuRound(20),
                                colors = CardDefaults.cardColors(containerColor = GlassFill),
                                border = null
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(yuRound(14))
                                                .background(dev.asfakul.yumeiro.ui.theme.rememberArtBrush(album.name)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Album,
                                                contentDescription = null,
                                                tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(28.dp)
                                            )
                                            // Artwork is drawn on top of the fallback icon; if it fails to load the icon stays visible.
                                            if (!album.albumArtUri.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = album.albumArtUri,
                                                    contentDescription = album.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = album.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${album.artist} · ${if (album.trackCount == 1) "1 song" else "${album.trackCount} songs"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }

                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = if (isExpanded) tr(R.string.collapse, "Collapse") else tr(R.string.expand, "Expand"),
                                            tint = TextTertiary
                                        )
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        Column(modifier = Modifier.padding(top = 10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                Button(
                                                    onClick = {
                                                        if (album.tracks.isNotEmpty()) {
                                                            onTrackClick(album.tracks.first(), album.tracks)
                                                        }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                                                    shape = yuRound(16),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PlayArrow,
                                                        contentDescription = null,
                                                        tint = OnAccent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(stringResource(R.string.play_album), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            album.tracks.forEach { track ->
                                                TrackItemRow(
                                                    track = track,
                                                    isSelected = currentPlayingTrack?.id == track.id,
                                                    onTrackClick = { onTrackClick(track, album.tracks) },
                                                    onToggleFavorite = { onToggleFavorite(track.id) },
                                                    onLongClick = { onTrackOptionsClick(track) },
                                                    onMoreOptionsClick = { onTrackOptionsClick(track) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(110.dp)) }
                    }
                }
            }

            2 -> {
                // Artists Tab
                if (artists.isEmpty()) {
                    EmptyMediaView(
                        title = tr(R.string.no_artists_found, "No artists found"),
                        subtitle = tr(R.string.artists_appear_here_once_songs_are, "Artists appear here once songs are on this phone."),
                        buttonText = tr(R.string.scan_again, "Scan again"),
                        onButtonClick = onRescanClick,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("music_artists"),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("artists_list"),
                        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(artists, key = { "ar_${it.name}" }) { artist ->
                            val isExpanded = expandedArtistName == artist.name
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(yuRound(20))
                                    .clickable {
                                        expandedArtistName = if (isExpanded) null else artist.name
                                    }
                                    .testTag("artist_card_${artist.name}"),
                                shape = yuRound(20),
                                colors = CardDefaults.cardColors(containerColor = GlassFill),
                                border = null
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .background(SpotifyGreen.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = SpotifyGreen,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = artist.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = "${if (artist.trackCount == 1) "1 song" else "${artist.trackCount} songs"} · ${if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }

                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = if (isExpanded) tr(R.string.collapse, "Collapse") else tr(R.string.expand, "Expand"),
                                            tint = TextTertiary
                                        )
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        Column(modifier = Modifier.padding(top = 10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                Button(
                                                    onClick = {
                                                        if (artist.tracks.isNotEmpty()) {
                                                            onTrackClick(artist.tracks.first(), artist.tracks)
                                                        }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                                                    shape = yuRound(16),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PlayArrow,
                                                        contentDescription = null,
                                                        tint = OnAccent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(stringResource(R.string.play_all), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            artist.tracks.forEach { track ->
                                                TrackItemRow(
                                                    track = track,
                                                    isSelected = currentPlayingTrack?.id == track.id,
                                                    onTrackClick = { onTrackClick(track, artist.tracks) },
                                                    onToggleFavorite = { onToggleFavorite(track.id) },
                                                    onLongClick = { onTrackOptionsClick(track) },
                                                    onMoreOptionsClick = { onTrackOptionsClick(track) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(110.dp)) }
                    }
                }
            }

            3 -> {
                // Folders Tab
                if (folders.isEmpty()) {
                    EmptyMediaView(
                        title = tr(R.string.no_music_folders_found, "No music folders found"),
                        subtitle = tr(R.string.folders_that_hold_songs_show_up, "Folders that hold songs show up here."),
                        buttonText = tr(R.string.scan_again, "Scan again"),
                        onButtonClick = onRescanClick,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("music_folders"),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("music_folders_list"),
                        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(folders, key = { "f_${it.path}_${it.name}" }) { folder ->
                            val isExpanded = expandedFolderPath == folder.path
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(yuRound(20))
                                    .clickable {
                                        expandedFolderPath = if (isExpanded) null else folder.path
                                    }
                                    .testTag("folder_card_${folder.name}"),
                                shape = yuRound(20),
                                colors = CardDefaults.cardColors(containerColor = GlassFill),
                                border = null
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(yuRound(12))
                                                .background(SpotifyGreen.copy(alpha = 0.15f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = SpotifyGreen,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = folder.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                            Text(
                                                // The path tells apart two folders with the same name.
                                                text = listOfNotNull(
                                                    if (folder.trackCount == 1) "1 song" else "${folder.trackCount} songs",
                                                    shortFolderPath(folder.path),
                                                ).joinToString(" · "),
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.MiddleEllipsis,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }

                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = if (isExpanded) tr(R.string.collapse, "Collapse") else tr(R.string.expand, "Expand"),
                                            tint = TextTertiary
                                        )
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        Column(modifier = Modifier.padding(top = 10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                Button(
                                                    onClick = {
                                                        if (folder.tracks.isNotEmpty()) {
                                                            onTrackClick(folder.tracks.first(), folder.tracks)
                                                        }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                                                    shape = yuRound(16),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PlayArrow,
                                                        contentDescription = null,
                                                        tint = OnAccent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(stringResource(R.string.play_folder), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            folder.tracks.forEach { track ->
                                                TrackItemRow(
                                                    track = track,
                                                    isSelected = currentPlayingTrack?.id == track.id,
                                                    onTrackClick = { onTrackClick(track, folder.tracks) },
                                                    onToggleFavorite = { onToggleFavorite(track.id) },
                                                    onLongClick = { onTrackOptionsClick(track) },
                                                    onMoreOptionsClick = { onTrackOptionsClick(track) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(110.dp)) }
                    }
                }
            }
        }
    }
}

/** Where the Music tab plays from. Saved as [key] so the choice survives rotation. */
enum class MusicMode(val key: String) { DEVICE("device"), ONLINE("online"), MIX("mix");
    companion object {
        fun of(key: String?): MusicMode = entries.firstOrNull { it.key == key } ?: DEVICE
        /**
         * r31 corrections item 3 (replaces r31 §6 "Mix by default"): Music opens on online audio (YouTube Music)
         * when there is internet; offline it is your device audio. The Online / Offline sheet picks another.
         */
        fun defaultFor(online: Boolean): MusicMode = if (online) ONLINE else DEVICE
        /**
         * The mode after the connection changes. r31 §6: offline always shows the device audio (Online and the Mix
         * need the internet for their YouTube Music half); online, a mode the user opened stays, else online audio. Pure.
         */
        fun follow(current: MusicMode, online: Boolean, picked: MusicMode?): MusicMode = when {
            !online -> DEVICE
            picked != null -> picked
            else -> defaultFor(online)
        }
        /** Back on another view of the Music page returns to the default (online audio, item 3) while online. */
        fun backTo(current: MusicMode, online: Boolean): MusicMode? = if (online && current != ONLINE) ONLINE else null
    }
}

/** Header title of the Music tab for a mode ("On device", "Online", "Mix"). */
fun musicSourceTitle(mode: MusicMode): String = when (mode) { MusicMode.DEVICE -> tr(R.string.on_device, "On device"); MusicMode.ONLINE -> tr(R.string.online, "Online"); MusicMode.MIX -> tr(R.string.mix, "Mix") }

/** The Music source menu: where songs come from, each with its live status. */
fun musicSourceOptions(songCount: Int, online: Boolean): List<dev.asfakul.yumeiro.ui.components.SourceOption> = listOf(
    // r31 corrections item 3: the Online / Offline sheet (the Mix of both stays as the third choice).
    dev.asfakul.yumeiro.ui.components.SourceOption(
        "online", tr(R.string.online, "Online"), tr(R.string.search_and_stream_from_youtube_music, "Search and stream from YouTube Music"),
        if (online) tr(R.string.streaming, "Streaming") else tr(R.string.needs_internet, "Needs internet"),
        dev.asfakul.yumeiro.ui.icons.HugeIcons.Wifi01, "music_source_online", attention = !online,
    ),
    dev.asfakul.yumeiro.ui.components.SourceOption(
        "device", tr(R.string.offline, "Offline"), tr(R.string.songs_on_this_phone, "Songs, albums and folders on this phone"),
        if (songCount == 1) "1 song" else "$songCount songs",
        dev.asfakul.yumeiro.ui.icons.HugeIcons.WifiOff01, "music_source_device", attention = songCount == 0,
    ),
    dev.asfakul.yumeiro.ui.components.SourceOption(
        "mix", tr(R.string.mix, "Mix"), tr(R.string.your_songs_and_online_picks_in, "Your songs and online picks in one place"),
        if (online) tr(R.string.device_online, "Device + online") else tr(R.string.device_part_only, "Device part only"),
        dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02, "music_source_mix",
    ),
)


/** "/storage/emulated/0/Music/Anime" → "Music/Anime"; null when the path adds nothing. */
internal fun shortFolderPath(path: String): String? {
    // MediaStore sometimes reports "<unknown>" for a segment; drop those rather than show them.
    val p = path.trim().split('/').filterNot { it.equals("<unknown>", true) }.joinToString("/").trimEnd('/')
    if (p.isBlank()) return null
    val short = p.replace(RX_MUSICSCREEN_1, "").replace(RX_MUSICSCREEN_2, tr(R.string.sd_card, "SD card/"))
    return short.trimEnd('/').ifBlank { null }
}

/** G7-L5-D: "1 track", "12 tracks". */
internal fun tracksLabel(n: Int): String = if (n == 1) "1 track" else "$n tracks"
