/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import androidx.compose.foundation.background
import dev.asfakul.yumeiro.ui.theme.glass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.reddit.RedditFeed
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.components.SkeletonList
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.screens.settings.SelectChip
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * r33 item 33: Reddit's Home is posts, at once — every saved subreddit together by default, or Popular, or one
 * subreddit (chips), in the picked order (Hot / New / Top with its range / Rising). A search shows its results here.
 * A post opens on reddit.com in Yumeiro's browser tab (its video plays in Yumeiro's player).
 */
@Composable
internal fun RedditHome(
    subs: List<String>, sort: RedditWeb.Sort, source: String?, time: RedditFeed.Time, searched: String?,
    onSort: (RedditWeb.Sort) -> Unit, onTime: (RedditFeed.Time) -> Unit, onSource: (String?) -> Unit, onClearSearch: () -> Unit,
    onOpenPost: (RedditFeed.Post) -> Unit, onOpenSite: (String) -> Unit,
) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val url = remember(subs, sort, source, time, searched) {
        if (searched != null) RedditFeed.searchUrl(searched, sort, time)!!
        else RedditFeed.feedUrl(if (source == null) subs else listOf(source), sort, time)
    }
    val siteUrl = remember(subs, sort, source, searched) {
        when {
            searched != null -> RedditWeb.searchUrl(searched, sort) ?: RedditWeb.homeUrl()
            source != null -> RedditWeb.subUrl(source, sort)
            else -> RedditWeb.homeUrl()
        }
    }
    var reload by remember { mutableIntStateOf(0) }
    var posts by remember { mutableStateOf<List<RedditFeed.Post>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(url, reload) {
        failed = false
        posts = if (reload == 0) RedditFeed.cached(url) else null
        if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.d("YuReddit", "feed $url cached=${posts?.size}")
        if (posts != null) return@LaunchedEffect
        withContext(Dispatchers.IO) { runCatching { RedditFeed.load(NetworkClient.get(context), url) } }
            .onSuccess { posts = it }.onFailure { failed = true }
            .also { r -> if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.d("YuReddit", "feed $url got=${r.getOrNull()?.size} error=${r.exceptionOrNull()}") }
    }

    // r33 (device runs 47289359732, 47292402290, 47292407047): when the skeleton showed first, posts that arrived
    // later sometimes never reached the screen; the state was only read inside the lazy content. Reading it here
    // recomposes the list with the loaded posts.
    val list = posts
    val loadFailed = failed
    LazyColumn(Modifier.fillMaxSize().testTag("reddit_list"), contentPadding = PaddingValues(bottom = 32.dp)) {
        item("sort") {
            Column(Modifier.padding(top = 10.dp)) {
                PillTabRow(
                    tabs = RedditWeb.Sort.entries.map { sortLabel(it) }, selectedIndex = sort.ordinal,
                    onSelect = { i -> onSort(RedditWeb.Sort.entries[i]) }, tagPrefix = "reddit_sort", modifier = Modifier.padding(horizontal = 16.dp),
                )
                if (sort == RedditWeb.Sort.TOP) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RedditFeed.Time.entries.forEach { t -> SelectChip(timeLabel(t), t == time, "reddit_time_${t.path}") { onTime(t) } }
                }
            }
        }
        item("source") {
            if (searched != null) Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp).testTag("reddit_results_head"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(R.string.rd_results, "Results for “%1\$s”", searched), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = onClearSearch, modifier = Modifier.testTag("reddit_results_close")) { Icon(Icons.Default.Close, tr(R.string.close, "Close"), tint = p.textSecondary) }
            } else Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SelectChip(tr(R.string.reddit_your_subs, "Your subreddits"), source == null, "reddit_src_all") { onSource(null) }
                SelectChip(tr(R.string.reddit_popular, "Popular"), source == "popular", "reddit_src_popular") { onSource("popular") }
                subs.forEach { n -> SelectChip("r/$n", source.equals(n, true), "reddit_src_$n") { onSource(n) } }
                // A subreddit opened from search but not saved still shows as the picked chip.
                if (source != null && source != "popular" && subs.none { it.equals(source, true) }) SelectChip("r/$source", true, "reddit_src_$source") {}
            }
        }
        if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.d("YuReddit", "list url=$url failed=$loadFailed posts=${list?.size}")
        when {
            loadFailed -> item("error") {
                StateMessage(Icons.Default.ErrorOutline, tr(R.string.rd_load_error, "Couldn't load Reddit right now"), null,
                    primary = tr(R.string.retry, "Retry") to { reload++ }, secondary = tr(R.string.rd_open_site, "Open on Reddit") to { onOpenSite(siteUrl) },
                    testTag = "reddit_feed_error", suggestions = false)
            }
            list == null -> item("loading") { SkeletonList(rows = 6, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("reddit_feed_loading"), trailing = true) }
            list.isEmpty() -> item("empty") {
                StateMessage(Icons.Default.Inbox, tr(R.string.rd_empty, "No posts here yet"), null,
                    secondary = tr(R.string.rd_open_site, "Open on Reddit") to { onOpenSite(siteUrl) }, testTag = "reddit_feed_empty", suggestions = false)
            }
            else -> items(list, key = { "p_" + it.id }) { post -> PostCard(post) { onOpenPost(post) } }
        }
    }
}

@Composable
private fun timeLabel(t: RedditFeed.Time): String = when (t) {
    RedditFeed.Time.DAY -> tr(R.string.sports_today, "Today")
    RedditFeed.Time.WEEK -> tr(R.string.rd_week, "This week")
    RedditFeed.Time.MONTH -> tr(R.string.rd_month, "This month")
    RedditFeed.Time.YEAR -> tr(R.string.rd_year, "This year")
    RedditFeed.Time.ALL -> tr(R.string.hx_range_all, "All time")
}

@Composable
private fun PostCard(post: RedditFeed.Post, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).glass(yuRound(18))
            .clickable(role = Role.Button, onClickLabel = post.title, onClick = onClick)
            .heightIn(min = 72.dp).padding(12.dp).testTag("reddit_post"),
    ) {
        Column(Modifier.weight(1f)) {
            val meta = listOfNotNull(post.sub?.let { "r/$it" }, post.author?.let { "u/$it" }, RedditFeed.age(post.published).ifBlank { null }).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = p.textTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(post.title, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            if (post.snippet.isNotBlank()) Text(post.snippet, color = p.textSecondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            post.link?.let { l -> runCatching { java.net.URI(l).host }.getOrNull()?.removePrefix("www.")?.let { host ->
                Text(host, color = p.accentBright, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            } }
        }
        post.thumb?.let { t ->
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(76.dp).clip(yuRound(12)).background(p.surfaceContainerHigh)) {
                coil.compose.AsyncImage(model = t, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
