/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.reddit.RedditFeed
import dev.asfakul.yumeiro.online.reddit.RedditFeed.Media
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * R28 item 23: public subreddit feeds. One subreddit at a time, exactly its own posts (see [RedditFeed]), newest page
 * appended as you scroll, refresh starts over. Clips open in Yumeiro's player with their sound; pictures and galleries
 * show in the feed; links to YouTube play in Yumeiro, other links and anything Yumeiro can't show open on Reddit.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RedditScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    remember { RedditPrefs.load(context); true }
    val subs by RedditPrefs.subs.collectAsState()
    val settings by RedditPrefs.settings.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    var sub by remember { mutableStateOf(subs.firstOrNull() ?: RedditPrefs.DEFAULT_SUBS.first()) }
    var sort by remember { mutableStateOf(settings.sort) }
    val posts = remember { mutableStateListOf<RedditFeed.Post>() }
    var after by remember { mutableStateOf<String?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableStateOf(0) }
    // A refresh is "settling" until its first page is in and the list is back at the top: while the kept key put the
    // viewport near the end, auto-load fetched page two at once (runs 46246253828 / 46246256300: count=10 after refresh).
    var settling by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<String?>(null) }
    val revealed = remember { mutableStateListOf<String>() }
    val list = rememberLazyListState()
    // Test probe (like SplashProbe): which rows are composed and how many posts are listed, so device tests poll the
    // feed without reading its semantics from the test thread (Compose threw "multithreaded access" on api36).
    androidx.compose.runtime.LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow { list.layoutInfo.visibleItemsInfo.map { it.key.toString() } to posts.size }
            .collect { (keys, n) ->
                RedditProbe.unsupported = posts.filter { it.media is Media.Unsupported }.map { it.id }.toSet()
                RedditProbe.composed = keys.toSet(); RedditProbe.count = n
            }
    }
    androidx.compose.runtime.DisposableEffect(list) {
        RedditProbe.list = list
        onDispose { if (RedditProbe.list === list) RedditProbe.list = null; RedditProbe.composed = emptySet() }
    }

    fun load(reset: Boolean) {
        if (loading && !reset) return
        val gen = if (reset) ++generation else generation
        if (reset) {
            posts.clear(); after = null; end = false; error = null; note = null; revealed.clear(); settling = true
        }
        loading = true
        val cursor = after
        val seen = posts.map { it.id }.toSet()
        // Main.immediate: the list scroll and frame waits below lay the list out, which must stay on the UI thread. Under
        // an unconfined effect dispatcher (Compose test rule) the continuation after the IO call ran on an IO worker
        // ("Detected multithreaded access to SnapshotStateObserver", runs 46261204910 / 46261202221).
        scope.launch(Dispatchers.Main.immediate) {
            val r = runCatching {
                RedditFeed.page(context, sub, sort, settings.range, cursor, seen, settings.showPinned, adult)
            }
            if (gen != generation) return@launch // a newer refresh / another subreddit took over
            // A next page that no longer follows the list (it moved on meanwhile) is dropped, and nothing already listed
            // is added again: the list keys rows by post id, and a repeated id crashed the feed on TV
            // (run 46259959031, tv-api34: "Key \"b1\" was already used" after a refresh).
            if (!reset && cursor != after) return@launch
            loading = false
            r.onSuccess { pg ->
                val have = posts.mapTo(HashSet()) { it.id }
                val shown = (if (settings.mediaOnly) pg.posts.filter { it.media is Media.Clip || it.media is Media.Image || it.media is Media.Gallery } else pg.posts)
                    .filter { have.add(it.id) }
                posts.addAll(shown)
                // A refresh or another subreddit starts at its first post. Done after the posts are in: the list keeps
                // the first visible item by key, so a jump made while it held only the loading row was undone
                // (runs 46192182028, 46193498663: refreshed list stayed at the bottom).
                after = pg.after
                end = pg.after == null
                if (reset) {
                    runCatching { list.scrollToItem(0) }
                    // Let one layout pass run at the top before auto-load may look at the viewport again.
                    androidx.compose.runtime.withFrameNanos { }
                    androidx.compose.runtime.withFrameNanos { }
                    if (gen == generation) settling = false
                }
                if (pg.posts.isEmpty() && posts.isEmpty()) note = tr(R.string.reddit_empty, "No posts here to show.")
            }.onFailure { e ->
                if (reset) settling = false
                error = when ((e as? RedditFeed.Refused)?.code) {
                    403, 429 -> tr(R.string.reddit_refused, "Reddit refused this network for now (blocked or too many requests). Try again in a minute, or on another network.")
                    404 -> tr(R.string.reddit_no_sub, "There is no public subreddit r/%1\$s.", sub)
                    else -> tr(R.string.reddit_offline, "Couldn't reach Reddit. Check the connection and try again.")
                }
            }
        }
    }

    LaunchedEffect(sub, sort, settings.showPinned, settings.mediaOnly, settings.range, adult) { load(reset = true) }
    LaunchedEffect(list, settings.autoLoad) {
        if (!settings.autoLoad) return@LaunchedEffect
        snapshotFlow { Triple(list.layoutInfo.visibleItemsInfo.lastOrNull()?.index, list.layoutInfo.totalItemsCount, settling) }
            .collect { (last, total, busy) -> if (!busy && !loading && !end && error == null && posts.isNotEmpty() && last != null && last >= total - 3) load(reset = false) }
    }

    fun openExternal(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { note = tr(R.string.reddit_no_browser, "No app on this device can open %1\$s", url) }
    }

    fun play(post: RedditFeed.Post, clip: Media.Clip) {
        if (opening != null) return
        opening = post.id
        scope.launch(Dispatchers.Main.immediate) {
            val audio = if (settings.directFile || (clip.hls == null && clip.dash == null)) RedditFeed.audioFor(context, clip) else null
            val req = RedditFeed.requestFor(post, clip, settings.directFile, audio)
            opening = null
            if (req == null) { note = tr(R.string.reddit_clip_gone, "This clip has no playable file any more."); return@launch }
            IncomingMedia.open(context, req)
        }
    }

    Column(Modifier.fillMaxSize().background(p.background).testTag("reddit_screen")) {
        SubPageHeader(
            title = tr(R.string.reddit, "Reddit"),
            subtitle = "r/$sub · " + sortLabel(sort),
            onBack = onBack,
        ) {
            Box {
                IconButton(onClick = { sortMenu = true }, modifier = Modifier.testTag("reddit_sort")) { Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.reddit_sort)) }
                dev.asfakul.yumeiro.ui.components.YuMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    RedditFeed.Sort.entries.forEach { s ->
                        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(sortLabel(s)) }, onClick = { sortMenu = false; sort = s }, modifier = Modifier.testTag("reddit_sort_${s.path}"))
                    }
                }
            }
            IconButton(onClick = { load(reset = true) }, modifier = Modifier.testTag("reddit_refresh")) { Icon(Icons.Default.Refresh, stringResource(R.string.reddit_refresh)) }
            IconButton(onClick = { showSettings = true }, modifier = Modifier.testTag("reddit_settings")) { Icon(Icons.Default.Settings, stringResource(R.string.reddit_settings)) }
        }
        LazyRow(
            Modifier.fillMaxWidth().testTag("reddit_subs"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(subs, key = { it.lowercase() }) { s ->
                val on = s.equals(sub, true)
                var menu by remember { mutableStateOf(false) }
                Box {
                    Text(
                        "r/$s", color = if (on) p.onAccent else p.textPrimary, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.heightIn(min = 40.dp).clip(yuRound(20)).background(if (on) p.accent else p.surfaceContainerHigh)
                            .combinedClickable(onClickLabel = s, role = Role.Tab, onLongClick = { menu = true }, onClick = { sub = s })
                            .padding(horizontal = 14.dp, vertical = 10.dp).testTag("reddit_sub_${s.lowercase()}"),
                    )
                    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.reddit_remove_sub, s)) }, onClick = {
                            menu = false; RedditPrefs.remove(context, s)
                            if (on) RedditPrefs.subs.value.firstOrNull()?.let { sub = it }
                        })
                    }
                }
            }
            item(key = "add") {
                Row(
                    Modifier.heightIn(min = 40.dp).clip(yuRound(20)).background(p.surfaceContainerHigh)
                        .clickable(role = Role.Button) { adding = true }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("reddit_add"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Add, null, tint = p.textPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.reddit_add_sub), color = p.textPrimary, fontSize = 13.sp)
                }
            }
        }
        val countText = stringResource(R.string.reddit_count, posts.size, sub)
        LazyColumn(
            // How many posts are listed, read by screen readers (and by the strict-feed test).
            Modifier.fillMaxSize().testTag("reddit_list").semantics { stateDescription = countText },
            state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            note?.let { n -> item(key = "note") { Text(n, color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.testTag("reddit_note")) } }
            items(posts, key = { it.id }) { post ->
                RedditPostCard(
                    post = post,
                    blurred = settings.blurSpoilers && (post.spoiler || post.nsfw) && post.id !in revealed,
                    opening = opening == post.id,
                    onReveal = { revealed += post.id },
                    onPlay = { c -> play(post, c) },
                    onYouTube = { id -> dev.asfakul.yumeiro.youtube.YouTubePlayback.playVideo(context, dev.asfakul.yumeiro.youtube.YtItem(id = id, url = "https://www.youtube.com/watch?v=$id", title = post.title, channel = "r/${post.subreddit}")) },
                    onOpen = { openExternal(it) },
                )
            }
            if (error != null) item(key = "error") {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error!!, color = p.textSecondary, fontSize = 14.sp, modifier = Modifier.testTag("reddit_error"))
                    TextButton(onClick = { error = null; load(reset = posts.isEmpty()) }, modifier = Modifier.heightIn(min = 48.dp).testTag("reddit_retry")) { Text(stringResource(R.string.reddit_try_again)) }
                }
            }
            if (loading) item(key = "loading") {
                dev.asfakul.yumeiro.ui.components.SkeletonList(rows = if (posts.isEmpty()) 4 else 1, modifier = Modifier.padding(vertical = 8.dp).testTag("reddit_loading"))
            } else if (!end && error == null && posts.isNotEmpty() && !settings.autoLoad) item(key = "more") {
                TextButton(onClick = { load(reset = false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("reddit_more")) { Text(stringResource(R.string.reddit_more)) }
            } else if (end && posts.isNotEmpty()) item(key = "end") {
                Text(stringResource(R.string.reddit_end, sub), color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("reddit_end"))
            }
        }
    }

    if (adding) {
        var input by remember { mutableStateOf("") }
        var bad by remember { mutableStateOf(false) }
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.reddit_add_sub)) },
            text = {
                OutlinedTextField(input, { input = it.take(80); bad = false }, singleLine = true, isError = bad,
                    placeholder = { Text("r/anime") },
                    supportingText = { if (bad) Text(stringResource(R.string.reddit_bad_name)) },
                    modifier = Modifier.testTag("reddit_add_input"))
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = RedditPrefs.add(context, input)
                    if (n == null) bad = true else { adding = false; sub = n }
                }, modifier = Modifier.testTag("reddit_add_ok")) { Text(stringResource(R.string.reddit_add)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.close)) } },
        )
    }

    if (showSettings) {
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(stringResource(R.string.reddit_settings)) },
            text = {
                Column(Modifier.testTag("reddit_settings_sheet")) {
                    fun set(s: RedditPrefs.Settings) = RedditPrefs.update(context, s)
                    SettingRow(stringResource(R.string.reddit_set_direct), stringResource(R.string.reddit_set_direct_desc), settings.directFile, "reddit_set_direct") { set(settings.copy(directFile = it)) }
                    SettingRow(stringResource(R.string.reddit_set_pinned), null, settings.showPinned, "reddit_set_pinned") { set(settings.copy(showPinned = it)) }
                    SettingRow(stringResource(R.string.reddit_set_media), null, settings.mediaOnly, "reddit_set_media") { set(settings.copy(mediaOnly = it)) }
                    SettingRow(stringResource(R.string.reddit_set_auto), null, settings.autoLoad, "reddit_set_auto") { set(settings.copy(autoLoad = it)) }
                    SettingRow(stringResource(R.string.reddit_set_blur), null, settings.blurSpoilers, "reddit_set_blur") { set(settings.copy(blurSpoilers = it)) }
                    Text(stringResource(R.string.reddit_set_top), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(RedditFeed.Range.entries) { r ->
                            val on = settings.range == r
                            Text(r.q, color = if (on) p.onAccent else p.textPrimary, fontSize = 12.sp,
                                modifier = Modifier.heightIn(min = 36.dp).clip(yuRound(18)).background(if (on) p.accent else p.surfaceContainerHigh)
                                    .clickable(role = Role.RadioButton) { set(settings.copy(range = r)) }.padding(horizontal = 10.dp, vertical = 9.dp).testTag("reddit_range_${r.q}"))
                        }
                    }
                    Text(stringResource(R.string.reddit_set_adult), color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }, modifier = Modifier.testTag("reddit_settings_done")) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun sortLabel(s: RedditFeed.Sort): String = when (s) {
    RedditFeed.Sort.HOT -> stringResource(R.string.reddit_sort_hot)
    RedditFeed.Sort.NEW -> stringResource(R.string.reddit_sort_new)
    RedditFeed.Sort.TOP -> stringResource(R.string.reddit_sort_top)
    RedditFeed.Sort.RISING -> stringResource(R.string.reddit_sort_rising)
}

@Composable
private fun SettingRow(title: String, desc: String?, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val p = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Switch) { onChange(!on) }.padding(vertical = 4.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.textPrimary, fontSize = 14.sp)
            desc?.let { Text(it, color = p.textTertiary, fontSize = 12.sp) }
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun RedditPostCard(
    post: RedditFeed.Post, blurred: Boolean, opening: Boolean,
    onReveal: () -> Unit, onPlay: (Media.Clip) -> Unit, onYouTube: (String) -> Unit, onOpen: (String) -> Unit,
) {
    val p = LocalMtPalette.current
    val m = post.media
    Column(Modifier.fillMaxWidth().clip(yuRound(16)).background(p.surfaceContainerHigh).padding(12.dp).testTag("reddit_post_${post.id}")) {
        Text(
            listOfNotNull(if (post.pinned) stringResource(R.string.reddit_pinned) else null, "u/${post.author}", "▲ ${post.score}", stringResource(R.string.reddit_comments, post.comments))
                .joinToString(" · "),
            color = if (post.pinned) p.accent else p.textTertiary, fontSize = 12.sp, maxLines = 1,
        )
        Text(post.title, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.size(8.dp))
        when (m) {
            is Media.Clip -> Preview(post.thumb, blurred, onReveal, ratio(m.width, m.height), Modifier.testTag("reddit_clip_${post.id}"), onClick = { onPlay(m) }) {
                Icon(Icons.Default.PlayArrow, stringResource(R.string.reddit_play), tint = Color.White,
                    modifier = Modifier.size(56.dp).clip(yuRound(28)).background(Color.Black.copy(alpha = 0.55f)).padding(10.dp))
                Badge(listOfNotNull(if (m.gif) "GIF" else null, m.durationS.takeIf { it > 0 }?.let { "%d:%02d".format(it / 60, it % 60) }, if (opening) "…" else null).joinToString(" · "))
            }
            is Media.Image -> Preview(m.url, blurred, onReveal, ratio(m.width, m.height), Modifier.testTag("reddit_image_${post.id}"), onClick = { onOpen(m.url) }) {
                if (m.animated) Badge("GIF")
            }
            is Media.Gallery -> Preview(m.images.first().url, blurred, onReveal, ratio(m.images.first().width, m.images.first().height), Modifier.testTag("reddit_gallery_${post.id}"), onClick = { onOpen(post.pageUrl) }) {
                Badge(stringResource(R.string.reddit_gallery, m.images.size))
            }
            is Media.Link -> if (m.youtubeId != null) {
                Preview(post.thumb ?: "https://i.ytimg.com/vi/${m.youtubeId}/hqdefault.jpg", blurred, onReveal, 16f / 9f, Modifier.testTag("reddit_youtube_${post.id}"), onClick = { onYouTube(m.youtubeId) }) {
                    Icon(Icons.Default.PlayArrow, stringResource(R.string.reddit_play), tint = Color.White,
                        modifier = Modifier.size(56.dp).clip(yuRound(28)).background(Color.Black.copy(alpha = 0.55f)).padding(10.dp))
                    Badge("YouTube")
                }
            } else {
                Row(Modifier.fillMaxWidth().clip(yuRound(10)).background(p.accent.copy(alpha = 0.10f)).clickable(role = Role.Button) { onOpen(m.url) }
                    .heightIn(min = 48.dp).padding(10.dp).testTag("reddit_link_${post.id}"), verticalAlignment = Alignment.CenterVertically) {
                    post.thumb?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(yuRound(8))); Spacer(Modifier.width(10.dp)) }
                    Text(m.domain, color = p.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Media.Text -> if (post.selftext.isNotBlank()) Text(post.selftext, color = p.textSecondary, fontSize = 13.sp, maxLines = 5, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpen(post.pageUrl) })
            is Media.Unsupported -> Row(Modifier.fillMaxWidth().clip(yuRound(10)).background(p.accent.copy(alpha = 0.08f)).padding(10.dp).testTag("reddit_unsupported_${post.id}"), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reddit_unsupported, m.what), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { onOpen(post.pageUrl) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.reddit_open_on_reddit)) }
            }
        }
    }
}

private fun ratio(w: Int, h: Int): Float = if (w > 0 && h > 0) (w.toFloat() / h).coerceIn(0.6f, 2.2f) else 16f / 9f

@Composable
private fun Preview(url: String?, blurred: Boolean, onReveal: () -> Unit, ratio: Float, modifier: Modifier, onClick: () -> Unit, overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val p = LocalMtPalette.current
    Box(
        modifier.fillMaxWidth().aspectRatio(ratio).clip(yuRound(12)).background(p.accent.copy(alpha = 0.12f))
            .clickable(role = Role.Button) { if (blurred) onReveal() else onClick() },
        contentAlignment = Alignment.Center,
    ) {
        url?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().let { m -> if (blurred) m.blur(24.dp) else m }) }
        if (blurred) Text(stringResource(R.string.reddit_tap_to_show), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(yuRound(8)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 10.dp, vertical = 6.dp))
        else overlay()
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Badge(text: String) {
    if (text.isBlank()) return
    Text(text, color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(yuRound(4))
        .background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp, vertical = 1.dp))
}

/** Test probe for the Reddit feed: the keys of the rows on screen, the listed post count and the list itself. */
object RedditProbe {
    @Volatile var composed: Set<String> = emptySet()
    @Volatile var count = 0
    /** Listed posts shown as an "Open on Reddit" card (polls, galleries the app can't show). */
    @Volatile var unsupported: Set<String> = emptySet()
    @Volatile internal var list: androidx.compose.foundation.lazy.LazyListState? = null
    /** Main thread only: jumps the feed to [index] on its next layout; false when it has no such row. */
    fun scrollTo(index: Int): Boolean {
        val l = list ?: return false
        if (index >= l.layoutInfo.totalItemsCount) return false
        l.requestScrollToItem(index); return true
    }
}
