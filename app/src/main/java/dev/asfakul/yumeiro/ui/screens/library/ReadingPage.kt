/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/*
 * r31 §8 (group F2): Reading = Manga + Novels tabs. One switch on top (the same tab look as Extensions), the
 * pick is kept; each tab is a shelf: Continue reading, then the saved covers, with Browse and Add sources.
 */

/** The Reading page's two tabs; [tag] is stored and used in test tags. */
enum class ReadingTab(val tag: String) {
    MANGA("manga"), NOVELS("novels");

    companion object {
        fun from(tag: String?): ReadingTab = entries.firstOrNull { it.tag == tag } ?: MANGA
        private const val PREFS = "reading_page"
        private const val KEY = "tab"
        fun load(c: Context): ReadingTab = from(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
        fun save(c: Context, t: ReadingTab) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, t.tag).apply() }
    }
}

@Composable
private fun ReadingTabs(tab: ReadingTab, onPick: (ReadingTab) -> Unit) {
    val p = LocalMtPalette.current
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("reading_tabs"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReadingTab.entries.forEach { t ->
            val on = t == tab
            val bg by animateColorAsState(if (on) p.accent else p.glass, tween(if (reduced) 0 else 180), label = "reading_tab")
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(yuRound(18)).background(bg)
                    .border(1.dp, if (on) Color.Transparent else p.accent.copy(alpha = 0.22f), yuRound(18))
                    .clickable(role = Role.Tab) { onPick(t) }.semantics { selected = on }
                    .padding(horizontal = 10.dp, vertical = 10.dp).testTag("reading_tab_${t.tag}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (t == ReadingTab.MANGA) tr(R.string.manga, "Manga") else tr(R.string.novels, "Novels"),
                    color = if (on) p.onAccent else p.textSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
        }
    }
}

/** The Reading page body under its top bar: the tabs, then the Manga or the Novels shelf. */
@Composable
fun ReadingPage(
    onBrowseManga: () -> Unit, onOpenManga: (MangaItem) -> Unit, onOpenMangaSources: () -> Unit, onResumeManga: ((MangaLibrary.Entry) -> Unit)?,
    onBrowseNovels: () -> Unit, onOpenNovel: (NovelItem) -> Unit, onOpenNovelSources: () -> Unit, onResumeNovel: ((NovelLibrary.Entry) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(ReadingTab.load(context)) }
    Column(modifier.fillMaxSize().testTag("reading_page")) {
        ReadingTabs(tab) { t -> tab = t; ReadingTab.save(context, t) }
        dev.asfakul.yumeiro.ui.components.TabSwap(tab, { it.ordinal }, Modifier.fillMaxSize(), label = "reading_tab_swap") { t ->
            when (t) {
                ReadingTab.MANGA -> ReadingLibraryContent(onBrowse = onBrowseManga, onOpenTitle = onOpenManga, onOpenSources = onOpenMangaSources, onResume = onResumeManga)
                ReadingTab.NOVELS -> NovelShelfContent(onBrowse = onBrowseNovels, onOpenNovel = onOpenNovel, onOpenSources = onOpenNovelSources, onResume = onResumeNovel)
            }
        }
    }
}

/** Novels tab: the same shelf as Manga, for saved novels and the ones being read. */
@Composable
fun NovelShelfContent(onBrowse: () -> Unit, onOpenNovel: (NovelItem) -> Unit, onOpenSources: () -> Unit, onResume: ((NovelLibrary.Entry) -> Unit)?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { NovelLibrary.ensureLoaded(context) } }
    val library by NovelLibrary.entries.collectAsState()
    val reading = remember(library) { library.values.filter { it.readAt > 0 && !it.chapterPath.isNullOrBlank() }.sortedByDescending { it.readAt } }
    val saved = remember(library) { library.values.filter { it.saved }.sortedBy { it.name.lowercase() } }
    fun item(e: NovelLibrary.Entry) = NovelItem(e.pluginId, e.name, e.path, e.cover)
    LazyColumn(
        modifier.fillMaxSize().testTag("reading_novels"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("reading_novels"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 140.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("hero") {
            LibraryHero(
                overline = tr(R.string.your_shelf, "Your shelf"), title = tr(R.string.novels, "Novels"),
                subtitle = if (library.isEmpty()) tr(R.string.reading_novels_sub, "Read from LNReader, Legado and Mangayomi sources")
                else tr(R.string.reading_progress, "%1\$s saved · %2\$s in progress", saved.size, reading.size),
                glyph = "書", testTag = "lib_novel_hero", onClick = onBrowse,
                trailing = { RoundAction(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.browse_novels, "Browse novels"), filled = true, testTag = "lib_browse_novels", onClick = onBrowse) },
            )
        }
        if (reading.isNotEmpty()) {
            item("cr_h") { LibrarySectionHeader("Continue reading") }
            item("cr") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(reading.take(20), key = { "ncr_" + it.key }) { e ->
                        NovelShelfCover(e, e.chapterName) { val r = onResume; if (r != null) r(e) else onOpenNovel(item(e)) }
                    }
                }
            }
        }
        item("sv_h") { LibrarySectionHeader("Saved", if (saved.isEmpty()) null else tr(R.string.titles, "%1\$s titles", saved.size), tr(R.string.browse, "Browse"), onBrowse) }
        if (saved.isEmpty()) item("sv_empty") {
            Column(Modifier.fillMaxWidth().clip(yuRound(20)).background(GlassFill).padding(18.dp).testTag("reading_novels_empty")) {
                Text(tr(R.string.nothing_on_your_shelf_yet, "Nothing on your shelf yet"), color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(tr(R.string.tap_the_bookmark_on_a_novel, "Tap the bookmark on a novel to keep it here."), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    tr(R.string.open_novel_sources, "Open novel sources"), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(yuRound(20)).background(SpotifyGreen).clickable(role = Role.Button, onClick = onOpenSources)
                        .padding(horizontal = 16.dp, vertical = 8.dp).testTag("reading_novels_sources"),
                )
            }
        } else items(saved.chunked(3), key = { r -> "nsv_" + r.joinToString { it.key } }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { e -> Box(Modifier.weight(1f)) { NovelShelfCover(e, e.chapterName, fill = true) { onOpenNovel(item(e)) } } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun NovelShelfCover(e: NovelLibrary.Entry, subtitle: String?, fill: Boolean = false, onClick: () -> Unit) {
    Column(
        (if (fill) Modifier.fillMaxWidth() else Modifier.width(108.dp)).clip(yuRound(14))
            .clickable(role = Role.Button, onClickLabel = e.name, onClick = onClick).padding(bottom = 10.dp).testTag("reading_novel_cover"),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(yuRound(14)).background(GlassFill)) {
            dev.asfakul.yumeiro.ui.screens.online.PosterImage(
                e.cover, dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(e.pluginId), Modifier.fillMaxSize(), fallbackIcon = Icons.AutoMirrored.Filled.MenuBook,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(e.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
        subtitle?.let { Text(it, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
