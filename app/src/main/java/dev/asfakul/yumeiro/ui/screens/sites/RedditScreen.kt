/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import dev.asfakul.yumeiro.ui.theme.pageBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.YuSectionHeader
import dev.asfakul.yumeiro.ui.components.sheetDragHandle
import dev.asfakul.yumeiro.ui.screens.stream.PageStreamFinderDialog
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Reddit's brand orange (OrangeRed), used only for the Reddit mark. */
internal val RedditOrange = Color(0xFFFF4500)

/** The Reddit mark: the white Snoo on Reddit orange, round. */
@Composable
internal fun RedditMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(yuRound(size.value.toInt() / 2)).background(RedditOrange), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_brand_reddit), null, tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

/**
 * r31 §12: the Reddit page. Reddit's own site, inside Yumeiro: saved subreddits, the order they open in, search,
 * Home, Popular and sign-in. Every one opens reddit.com in Yumeiro's browser tab (kept while a video plays, Yumeiro
 * plays the page's videos). Why the site and not a feed of Yumeiro's own: see [RedditWeb].
 */
@Composable
fun RedditScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    remember { RedditPrefs.load(context); true }
    val subs by RedditPrefs.subs.collectAsState()
    val settings by RedditPrefs.settings.collectAsState()
    val sort = settings.sort
    var query by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    // Without website tabs (flag off) the page opens here and closes with Back.
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val tabs = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.WEBSITE_TAB) }
    val tab by WebsiteTab.tab.collectAsState()

    fun open(url: String, name: String) {
        if (tabs) WebsiteTab.open(context, url, name) else page = url
    }

    val reason = tr(R.string.reddit_browsing, "Browsing Reddit. Press play on any video; Yumeiro plays it in its own player.")
    tab?.takeIf { tabs && it.visible && RedditWeb.isReddit(it.keep.pageUrl) }?.let { t ->
        androidx.compose.runtime.key(t.id) {
            PageStreamFinderDialog(
                pageUrl = t.keep.pageUrl, reason = reason, base = null, keep = t.keep,
                onMinimize = { WebsiteTab.minimize(byPlay = false) }, browser = true,
                onPlay = { req -> WebsiteTab.minimize(byPlay = true); IncomingMedia.open(context, req.copy(title = req.title.ifBlank { t.name })) },
                onDismiss = { WebsiteTab.close() },
                onNewTab = { url -> WebsiteTab.open(context, url, dev.asfakul.yumeiro.online.web.SavedSites.defaultName(url)) },
                onBackgroundTab = { url -> WebsiteTab.openBackground(url, dev.asfakul.yumeiro.online.web.SavedSites.defaultName(url)) },
                onCloseTab = { WebsiteTab.close() },
            )
        }
    }
    page?.let { url ->
        PageStreamFinderDialog(
            pageUrl = url, reason = reason, base = null, browser = true,
            onPlay = { req -> IncomingMedia.open(context, req.copy(title = req.title.ifBlank { tr(R.string.reddit, "Reddit") })) },
            onDismiss = { page = null },
        )
    }

    Column(Modifier.fillMaxSize().pageBackground().testTag("reddit_screen")) {
        SubPageHeader(
            title = tr(R.string.reddit, "Reddit"), onBack = onBack,
            subtitle = tr(R.string.reddit_hub_line, "The real Reddit, inside Yumeiro"),
        ) {
            IconButton(onClick = { open(RedditWeb.loginUrl(), tr(R.string.reddit, "Reddit")) }, modifier = Modifier.testTag("reddit_sign_in")) {
                Icon(Icons.AutoMirrored.Filled.Login, tr(R.string.sign_in, "Sign in"), tint = p.textPrimary)
            }
            IconButton(onClick = { adding = true }, modifier = Modifier.testTag("reddit_add")) {
                Icon(Icons.Default.Add, tr(R.string.reddit_add_sub, "Add subreddit"), tint = p.textPrimary)
            }
        }
        LazyColumn(Modifier.fillMaxSize().testTag("reddit_list"), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item("search") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RedditMark(40.dp, Modifier.testTag("reddit_brand"))
                    Spacer(Modifier.width(12.dp))
                    fun go() { RedditWeb.searchUrl(query, sort)?.let { open(it, tr(R.string.reddit, "Reddit")) } }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(120) }, singleLine = true,
                        placeholder = { Text(tr(R.string.reddit_search_hint, "Search Reddit or type r/name"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = p.textSecondary) },
                        trailingIcon = {
                            if (query.isNotBlank()) IconButton(onClick = { go() }, modifier = Modifier.testTag("reddit_search_go")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, tr(R.string.search, "Search"), tint = p.accentBright)
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }),
                        shape = yuRound(24),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.accent, unfocusedBorderColor = p.outline, focusedTextColor = p.textPrimary, unfocusedTextColor = p.textPrimary),
                        modifier = Modifier.weight(1f).testTag("reddit_search"),
                    )
                }
            }
            item("sort") {
                Column(Modifier.padding(top = 14.dp)) {
                    Text(tr(R.string.reddit_sort, "Sort"), color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                    PillTabRow(
                        tabs = RedditWeb.Sort.entries.map { sortLabel(it) }, selectedIndex = sort.ordinal,
                        onSelect = { i -> RedditPrefs.update(context, settings.copy(sort = RedditWeb.Sort.entries[i])) }, tagPrefix = "reddit_sort",
                    )
                }
            }
            item("feeds") {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeedCard(Icons.Default.Home, tr(R.string.home, "Home"), "reddit_home", Modifier.weight(1f)) { open(RedditWeb.homeUrl(), tr(R.string.reddit, "Reddit")) }
                    FeedCard(Icons.Default.Whatshot, tr(R.string.reddit_popular, "Popular"), "reddit_popular", Modifier.weight(1f)) { open(RedditWeb.popularUrl(sort), "r/popular") }
                }
            }
            item("subs_head") {
                YuSectionHeader(tr(R.string.reddit_your_subs, "Your subreddits"), hint = sortLabel(sort), modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
            }
            if (subs.isEmpty()) item("subs_empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 20.dp).testTag("reddit_subs_empty"), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr(R.string.reddit_no_subs, "No subreddits saved yet."), color = p.textSecondary, fontSize = 14.sp)
                    Button(
                        onClick = { adding = true }, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                        modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp).testTag("reddit_subs_empty_add"),
                    ) { Text(tr(R.string.reddit_add_sub, "Add subreddit"), fontWeight = FontWeight.SemiBold) }
                }
            }
            items(subs, key = { "s_" + it.lowercase() }) { name ->
                SubRow(name, onOpen = { open(RedditWeb.subUrl(name, sort), "r/$name") }, onRemove = { RedditPrefs.remove(context, name) })
            }
            item("note") {
                Text(
                    tr(R.string.reddit_why_site, "Reddit no longer lets apps read posts without its approval, so Yumeiro opens reddit.com itself. Sign in there to see your own feed; press play on any video to watch it in Yumeiro."),
                    color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp).testTag("reddit_note"),
                )
            }
        }
    }

    if (adding) AddSubSheet(onDismiss = { adding = false }) { name -> adding = false; open(RedditWeb.subUrl(name, sort), "r/$name") }
}

@Composable
private fun sortLabel(s: RedditWeb.Sort): String = when (s) {
    RedditWeb.Sort.HOT -> stringResource(R.string.reddit_sort_hot)
    RedditWeb.Sort.NEW -> stringResource(R.string.reddit_sort_new)
    RedditWeb.Sort.TOP -> stringResource(R.string.reddit_sort_top)
    RedditWeb.Sort.RISING -> stringResource(R.string.reddit_sort_rising)
}

@Composable
private fun FeedCard(icon: ImageVector, label: String, tag: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        modifier.clip(yuRound(18)).background(p.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 12.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(yuRound(10)).background(RedditOrange.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = RedditOrange, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SubRow(name: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(yuRound(16)).background(p.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = "r/$name", onClick = onOpen)
            .heightIn(min = 56.dp).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp).testTag("reddit_sub_$name"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RedditMark(36.dp)
        Spacer(Modifier.width(12.dp))
        Text("r/$name", color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onRemove, modifier = Modifier.testTag("reddit_remove_$name")) {
            Icon(Icons.Default.Close, tr(R.string.reddit_remove_sub, "Remove r/%1\$s", name), tint = p.textSecondary)
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AddSubSheet(onDismiss: () -> Unit, onAdded: (String) -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    var input by rememberSaveable { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    fun add() { val n = RedditPrefs.add(context, input); if (n == null) bad = true else onAdded(n) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = p.surfaceContainerHigh, dragHandle = sheetDragHandle(), modifier = Modifier.testTag("reddit_add_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RedditMark(28.dp)
                Spacer(Modifier.width(10.dp))
                Text(tr(R.string.reddit_add_sub, "Add subreddit"), color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            OutlinedTextField(
                input, { input = it.take(80); bad = false }, singleLine = true, isError = bad,
                placeholder = { Text("r/anime") },
                supportingText = { if (bad) Text(tr(R.string.reddit_bad_name, "Type a subreddit name, like r/anime"), modifier = Modifier.testTag("reddit_add_error")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
                shape = yuRound(16),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("reddit_add_input"),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(tr(R.string.close, "Close")) }
                Button(
                    onClick = { add() }, colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("reddit_add_ok"),
                ) { Text(tr(R.string.reddit_add, "Add"), fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
