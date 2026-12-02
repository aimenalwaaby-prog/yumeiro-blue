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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/*
 * r31 §8 (group F1): the Library looks like a library. Saved shows and saved books stand as covers on a shelf
 * (a thin accent plank under them), each shelf with its count and "See all". Nothing saved, no shelf.
 */

/** What goes on the shelves, in order. Pure, so it is unit-tested. */
internal object LibraryShelves {
    const val MAX = 12

    enum class Kind { MANGA, NOVEL }

    /** One saved book (manga or novel) on the Reading shelf. */
    @Immutable
    data class Book(val kind: Kind, val owner: String, val url: String, val title: String, val cover: String?, val note: String?, val at: Long) {
        val key get() = kind.name + "|" + owner + "|" + url
    }

    /** My List shelf: listed or favourite titles, newest first. */
    fun myList(bookmarks: List<OnlineBookmarks.Bookmark>): List<OnlineBookmarks.Bookmark> =
        bookmarks.filter { it.listed || it.favorite }.sortedByDescending { it.addedAt }.take(MAX)

    /** Reading shelf: saved manga and saved novels together, the one touched last first. */
    fun reading(manga: List<MangaLibrary.Entry>, novels: Collection<NovelLibrary.Entry>): List<Book> =
        (manga.filter { it.saved }.map { Book(Kind.MANGA, it.providerId, it.url, it.title, it.cover, it.lastChapterName, it.updatedAt) } +
            novels.filter { it.saved }.map { Book(Kind.NOVEL, it.pluginId, it.path, it.name, it.cover, it.chapterName, maxOf(it.readAt, it.addedAt)) })
            .sortedByDescending { it.at }.take(MAX)

    /** How many are saved in all (the shelf shows at most [MAX]). */
    fun readingCount(manga: List<MangaLibrary.Entry>, novels: Collection<NovelLibrary.Entry>): Int = manga.count { it.saved } + novels.count { it.saved }
}

/** A shelf: header (kanji · label, title, See all), the covers in a row and the plank under them. */
@Composable
internal fun LibraryShelf(
    title: String, count: Int, tag: String, onSeeAll: () -> Unit,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxWidth().testTag(tag)) {
        dev.asfakul.yumeiro.ui.components.YuSection(
            kana = "棚", label = tr(R.string.lib_shelf_count, "%1\$s saved", count), title = title,
            top = 6.dp, action = tr(R.string.see_all, "See all"), onAction = onSeeAll, actionTag = tag + "_all",
        )
        Box(Modifier.fillMaxWidth()) {
            // The plank: a soft accent board the covers stand on, with a shadow line under it.
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(12.dp).offset(y = 2.dp)
                    .shadow(6.dp, yuRound(6), clip = false)
                    .clip(yuRound(6))
                    .background(Brush.verticalGradient(listOf(p.accent.copy(alpha = 0.34f), p.accent.copy(alpha = 0.12f))))
                    .testTag(tag + "_plank"),
            )
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp), content = content,
            )
        }
    }
}

/** One cover standing on a shelf: the cover, the title and a small note (chapter, status). */
@Composable
internal fun ShelfBook(title: String, note: String?, tag: String, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Column(
        Modifier.width(104.dp).clip(yuRound(12)).clickable(role = Role.Button, onClickLabel = title, onClick = onClick).testTag(tag),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.68f).shadow(4.dp, yuRound(10)).clip(yuRound(10)).background(GlassFill)) { cover() }
        Spacer(Modifier.height(6.dp))
        Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(note?.takeIf { it.isNotBlank() } ?: " ", color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
    }
}

/** The two Library shelves (My List, Reading) as list items; each shows only when something is on it. */
internal fun androidx.compose.foundation.lazy.LazyListScope.libraryShelves(
    myList: List<OnlineBookmarks.Bookmark>, books: List<LibraryShelves.Book>, booksCount: Int, savedCount: Int,
    onOpenTitle: (OnlineBookmarks.Bookmark) -> Unit, onOpenBook: (LibraryShelves.Book) -> Unit,
    onSeeMyList: () -> Unit, onSeeReading: () -> Unit,
) {
    if (myList.isNotEmpty()) item(key = "shelf_mylist") {
        LibraryShelf(tr(R.string.my_list, "My List"), savedCount, "lib_shelf_mylist", onSeeMyList) {
            items(myList, key = { "slm_" + it.key }) { b ->
                ShelfBook(b.name, b.status.takeIf { it != OnlineBookmarks.Status.NONE }?.label ?: b.api, "lib_shelf_title", { onOpenTitle(b) }) {
                    dev.asfakul.yumeiro.ui.screens.online.PosterImage(b.posterUrl, b.posterHeaders, Modifier.fillMaxSize())
                }
            }
        }
    }
    if (books.isNotEmpty()) item(key = "shelf_reading") {
        LibraryShelf(tr(R.string.reading, "Reading"), booksCount, "lib_shelf_reading", onSeeReading) {
            items(books, key = { "slr_" + it.key }) { b ->
                ShelfBook(b.title, b.note, "lib_shelf_book", { onOpenBook(b) }) {
                    if (b.kind == LibraryShelves.Kind.MANGA) dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage(b.owner, b.cover, Modifier.fillMaxSize())
                    else dev.asfakul.yumeiro.ui.screens.online.PosterImage(
                        b.cover, dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(b.owner), Modifier.fillMaxSize(), fallbackIcon = Icons.AutoMirrored.Filled.MenuBook,
                    )
                }
            }
        }
    }
}
