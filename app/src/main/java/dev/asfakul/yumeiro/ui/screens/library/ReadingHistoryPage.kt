/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.components.ClearHistoryBar
import dev.asfakul.yumeiro.ui.components.ReadingHistory
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/*
 * r36 B3 (#62-3): Reading's Continuing / History list, opened from the clock icon at the top right of the Manga /
 * Novels tabs (AnymeX keeps history on its own tab; the shelf stays the saved covers only). Newest first, one row
 * per title with the chapter reached and when; tap continues, the X removes the title (Undo toast), Clear empties.
 */

/** One title in a reading history. */
private class HistoryRow(val key: String, val title: String, val chapter: String?, val at: Long, val cover: @Composable (Modifier) -> Unit, val open: () -> Unit, val remove: () -> Unit)

@Composable
internal fun MangaHistoryList(onOpenTitle: (MangaItem) -> Unit, onResume: ((MangaLibrary.Entry) -> Unit)?) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaLibrary.load(context) } }
    val entries by MangaLibrary.entries.collectAsState()
    val rows = remember(entries) {
        entries.filter { it.lastChapterUrl != null }.sortedByDescending { it.updatedAt }.map { e ->
            HistoryRow(e.key, e.title, e.lastChapterName, e.updatedAt,
                cover = { m -> dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage(e.providerId, e.cover, m) },
                open = { val r = onResume; if (r != null) r(e) else onOpenTitle(MangaItem(e.providerId, e.url, e.title, e.cover)) },
                remove = { ReadingHistory.removeManga(context, e) })
        }
    }
    HistoryList(rows, tr(R.string.rh_manga_empty, "Titles you read are listed here with the chapter you reached."), "reading_manga_history_clear") { ReadingHistory.clearManga(context) }
}

@Composable
internal fun NovelHistoryList(onOpenNovel: (NovelItem) -> Unit, onResume: ((NovelLibrary.Entry) -> Unit)?) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { NovelLibrary.ensureLoaded(context) } }
    val library by NovelLibrary.entries.collectAsState()
    val rows = remember(library) {
        library.values.filter { it.readAt > 0 && !it.chapterPath.isNullOrBlank() }.sortedByDescending { it.readAt }.map { e ->
            HistoryRow(e.key, e.name, e.chapterName, e.readAt,
                cover = { m -> dev.asfakul.yumeiro.ui.screens.online.PosterImage(e.cover, dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(e.pluginId), m, fallbackIcon = Icons.AutoMirrored.Filled.MenuBook) },
                open = { val r = onResume; if (r != null) r(e) else onOpenNovel(NovelItem(e.pluginId, e.name, e.path, e.cover)) },
                remove = { ReadingHistory.removeNovel(context, e) })
        }
    }
    HistoryList(rows, tr(R.string.rh_manga_empty, "Titles you read are listed here with the chapter you reached."), "reading_novel_history_clear") { ReadingHistory.clearNovels(context) }
}

@Composable
private fun HistoryList(rows: List<HistoryRow>, empty: String, clearTag: String, onClear: () -> Unit) {
    if (rows.isEmpty()) {
        StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.nothing_read_yet, "Nothing read yet"), empty, testTag = "reading_history_empty")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("reading_history_page"),
        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(16.dp, 4.dp, 16.dp, 140.dp)), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("clear") { ClearHistoryBar(rows.size, onClear, clearTag) }
        items(rows, key = { it.key }) { r ->
            val now = remember { System.currentTimeMillis() }
            Row(
                Modifier.fillMaxWidth().animateItem().clip(yuRound(14)).background(GlassFill)
                    .clickable(role = Role.Button, onClickLabel = r.title, onClick = r.open).padding(8.dp).testTag("reading_history_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp, 68.dp).clip(yuRound(10)).background(GlassFill)) { r.cover(Modifier.fillMaxSize()) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(r.title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    r.chapter?.let { Text(it, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    if (r.at > 0) Text(
                        android.text.format.DateUtils.getRelativeTimeSpanString(r.at, now, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString(),
                        color = TextTertiary, fontSize = 11.sp, maxLines = 1,
                    )
                }
                IconButton(onClick = r.remove, modifier = Modifier.testTag("reading_history_remove")) {
                    Icon(Icons.Default.Close, tr(R.string.rh_remove, "Remove from history"), tint = TextTertiary)
                }
            }
        }
    }
}
