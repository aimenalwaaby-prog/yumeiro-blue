/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtPlaylists
import dev.asfakul.yumeiro.youtube.YtSubs
import dev.asfakul.yumeiro.youtube.YtUserPlaylist
import dev.asfakul.yumeiro.youtube.YtWatch

/** r36 B7 (#74-7): Subscribe / Subscribed pill for a channel (local follow, per profile). */
@Composable
fun YtSubscribeButton(url: String?, name: String, avatar: String?, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    val subs by YtSubs.items.collectAsState()
    LaunchedEffect(Unit) { YtSubs.load(context) }
    val on = subs.any { YtSubs.same(it.url, url) }
    val brush = rememberSignatureBrush()
    Row(
        modifier.clip(CircleShape).then(if (on) Modifier.background(GlassFill) else Modifier.background(brush))
            .clickable {
                val now = YtSubs.toggle(context, url, name, avatar)
                if (now) AppMessages.success(context, tr(R.string.yt_subscribed_to, "Subscribed to %1\$s", name))
                else AppMessages.show(context, tr(R.string.yt_unsubscribed_from, "Unsubscribed from %1\$s", name), actionLabel = tr(R.string.hx_undo, "Undo"), action = {
                    if (!YtSubs.isSubscribed(context, url)) YtSubs.toggle(context, url, name, avatar)
                })
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (on) { Icon(Icons.Default.Check, null, tint = TextSecondary, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)) }
        Text(
            if (on) tr(R.string.yt_subscribed, "Subscribed") else tr(R.string.yt_subscribe, "Subscribe"),
            color = if (on) TextSecondary else OnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }
}

/** r36 B7: the Subscriptions chip: followed channels on top, then their newest videos. */
@Composable
internal fun YtSubsPane(onOpenChannel: (url: String, name: String) -> Unit, onPlay: (YtItem, List<YtItem>) -> Unit) {
    val context = LocalContext.current
    val subs by YtSubs.items.collectAsState()
    var feed by remember { mutableStateOf<List<YtItem>?>(null) }
    val urls = remember(subs) { subs.map { it.url } }
    LaunchedEffect(urls) {
        if (urls.isEmpty()) { feed = emptyList(); return@LaunchedEffect }
        feed = runCatching { YtSubs.feed(context.applicationContext) }.getOrDefault(emptyList())
    }
    val list = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("yt_subs")
    LazyColumn(Modifier.fillMaxSize().testTag("youtube_subs"), state = list, contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(bottom = 160.dp))) {
        if (subs.isEmpty()) {
            item("subs_empty") { YtProblem(tr(R.string.yt_subs_empty, "Subscribe to a channel on its page or under a video. Its new videos show here."), null) }
            return@LazyColumn
        }
        item("subs_row") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(subs, key = { _, s -> "sub_" + s.url }) { i, s ->
                    Column(
                        Modifier.width(72.dp).clip(yuRound(14))
                            .combinedClickable(onClick = { onOpenChannel(s.url, s.name) }, onLongClick = {
                                YtSubs.toggle(context, s.url, s.name, s.avatar)
                                AppMessages.show(context, tr(R.string.yt_unsubscribed_from, "Unsubscribed from %1\$s", s.name), actionLabel = tr(R.string.hx_undo, "Undo"), action = {
                                    if (!YtSubs.isSubscribed(context, s.url)) YtSubs.toggle(context, s.url, s.name, s.avatar)
                                })
                            })
                            .testTag("youtube_sub_$i"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(56.dp).clip(CircleShape).background(GlassFill), contentAlignment = Alignment.Center) {
                            Text(s.name.take(1).uppercase(), color = TextPrimary, fontWeight = FontWeight.Bold)
                            if (s.avatar != null) PosterImage(s.avatar, emptyMap(), Modifier.fillMaxSize())
                        }
                        Text(s.name, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        val f = feed
        if (f == null) itemsIndexed(List(4) { it }, key = { i, _ -> "subsk$i" }) { _, _ -> SkeletonBlock(null, 220.dp, Modifier.padding(16.dp), yuRound(22)) }
        else if (f.isEmpty()) item("subs_none") { YtProblem(tr(R.string.yt_subs_feed_none, "No videos from your channels right now."), null) }
        else itemsIndexed(f, key = { _, it -> "sv_" + it.id }) { _, item ->
            YtVideoCard(item, wide = true, onChannel = { c -> c.channelUrl?.let { onOpenChannel(it, c.channel) } }) { onPlay(item, f) }
        }
    }
}

/** r36 B7: the Playlists chip: the user's playlists; one opens in place with Play all, remove, rename and delete. */
@Composable
internal fun YtPlaylistsPane(onPlay: (YtItem, List<YtItem>) -> Unit) {
    val context = LocalContext.current
    val lists by YtPlaylists.items.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<YtUserPlaylist?>(null) }
    LaunchedEffect(Unit) { YtPlaylists.load(context) }
    val open = lists.firstOrNull { it.id == openId }
    fun play(p: YtUserPlaylist, item: YtItem) { YtWatch.playFrom(p.name, p.items); onPlay(item, p.items) }
    if (open != null) {
        BackHandler { openId = null }
        LazyColumn(Modifier.fillMaxSize().testTag("youtube_playlist"), contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(bottom = 160.dp))) {
            item("pl_head") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { openId = null }, modifier = Modifier.testTag("youtube_playlist_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = TextPrimary) }
                    Column(Modifier.weight(1f)) {
                        Text(open.name, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(tr(R.string.yt_videos_count, "%1\$d videos", open.items.size), color = TextTertiary, fontSize = 12.sp)
                    }
                    IconButton(onClick = { renaming = open }, modifier = Modifier.testTag("youtube_playlist_rename")) { Icon(Icons.Default.Edit, stringResource(R.string.rename), tint = TextSecondary) }
                    IconButton(onClick = {
                        val gone = YtPlaylists.delete(context, open.id) ?: return@IconButton
                        openId = null
                        AppMessages.show(context, tr(R.string.yt_playlist_deleted, "Playlist deleted"), actionLabel = tr(R.string.hx_undo, "Undo"), action = { YtPlaylists.restore(context, gone.first, gone.second) })
                    }, modifier = Modifier.testTag("youtube_playlist_delete")) { Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = TextSecondary) }
                }
                if (open.items.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    YtChip(stringResource(R.string.play_all), true, leading = Icons.Default.PlayArrow, modifier = Modifier.testTag("youtube_playlist_play_all")) { play(open, open.items.first()) }
                }
            }
            if (open.items.isEmpty()) item("pl_empty") { YtProblem(tr(R.string.yt_playlist_empty, "Nothing here yet. Tap Save under a video to add it."), null) }
            itemsIndexed(open.items, key = { _, it -> "pv_" + it.id }) { i, item ->
                Box {
                    YtVideoCard(item, wide = true) { play(open, item) }
                    IconButton(
                        onClick = {
                            YtPlaylists.remove(context, open.id, item.id)
                            AppMessages.show(context, tr(R.string.yt_removed_from, "Removed from %1\$s", open.name), actionLabel = tr(R.string.hx_undo, "Undo"), action = {
                                if (!YtPlaylists.contains(context, open.id, item.id)) YtPlaylists.toggle(context, open.id, item)
                            })
                        },
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 20.dp).size(36.dp).clip(CircleShape)
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)).testTag("youtube_playlist_remove_$i"),
                    ) { Icon(Icons.Default.Close, stringResource(R.string.remove_2), tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize().testTag("youtube_playlists"), contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(bottom = 160.dp))) {
            item("pls_new") { YtPlaylistRow(null, stringResource(R.string.new_playlist), null, Modifier.testTag("youtube_playlist_new")) { creating = true } }
            if (lists.isEmpty()) item("pls_empty") { YtProblem(tr(R.string.yt_playlists_empty, "Make a playlist here or tap Save under a video."), null) }
            itemsIndexed(lists, key = { _, p -> "pl_" + p.id }) { i, p ->
                YtPlaylistRow(p.items.firstOrNull()?.thumbnail, p.name, tr(R.string.yt_videos_count, "%1\$d videos", p.items.size), Modifier.testTag("youtube_playlist_$i")) { openId = p.id }
            }
        }
    }
    if (creating) YtNameDialog(stringResource(R.string.new_playlist), "", onDismiss = { creating = false }) { n -> creating = false; YtPlaylists.create(context, n)?.let { openId = it.id } }
    renaming?.let { p -> YtNameDialog(stringResource(R.string.rename), p.name, onDismiss = { renaming = null }) { n -> renaming = null; YtPlaylists.rename(context, p.id, n) } }
}

@Composable
private fun YtPlaylistRow(thumb: String?, title: String, sub: String?, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(yuRound(12)).background(GlassFill), contentAlignment = Alignment.Center) {
            if (sub == null) Icon(Icons.Default.Add, null, tint = TextSecondary)
            else if (thumb != null) PosterImage(thumb, emptyMap(), Modifier.fillMaxSize(), Icons.Default.SmartDisplay)
            else Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = TextTertiary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** r36 B7: "Save" under a video: tick the playlists it belongs in, or make a new one with it. */
@Composable
fun YtSaveToPlaylistSheet(item: YtItem, open: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lists by YtPlaylists.items.collectAsState()
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { YtPlaylists.load(context) }
    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = open, onDismissRequest = onDismiss, title = tr(R.string.yt_save_to_playlist, "Save to playlist")) {
        lists.forEachIndexed { i, p ->
            val inIt = p.items.any { it.id == item.id }
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(if (inIt) Icons.Default.Check else Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = if (inIt) dev.asfakul.yumeiro.ui.theme.SpotifyGreen else TextSecondary) },
                onClick = {
                    val now = YtPlaylists.toggle(context, p.id, item)
                    AppMessages.success(context, if (now) tr(R.string.yt_added_to, "Added to %1\$s", p.name) else tr(R.string.yt_removed_from, "Removed from %1\$s", p.name))
                },
                modifier = Modifier.testTag("yt_save_playlist_$i"),
            )
        }
        dev.asfakul.yumeiro.ui.components.YuMenuItem(
            text = { Text(stringResource(R.string.new_playlist)) },
            leadingIcon = { Icon(Icons.Default.Add, null) },
            onClick = { onDismiss(); creating = true },
            modifier = Modifier.testTag("yt_save_new_playlist"),
        )
    }
    if (creating) YtNameDialog(stringResource(R.string.new_playlist), "", onDismiss = { creating = false }) { n ->
        creating = false
        YtPlaylists.create(context, n, item)?.let { AppMessages.success(context, tr(R.string.yt_added_to, "Added to %1\$s", it.name)) }
    }
}

@Composable
private fun YtNameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                text, { text = it.take(60) }, singleLine = true, placeholder = { Text(tr(R.string.yt_playlist_name, "Playlist name")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onDone(text) }),
                modifier = Modifier.fillMaxWidth().testTag("yt_playlist_name_input"),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(text) }, enabled = text.isNotBlank(), modifier = Modifier.testTag("yt_playlist_name_ok")) { Text(stringResource(if (initial.isEmpty()) R.string.create else R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
