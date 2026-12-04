package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * r31 §3: the YouTube and YouTube Music sections of the Yumix feed (they were on the old Home).
 * Each row follows the last thing played there and stays away until there is one.
 */
object YumixYouTube {
    const val ROW_MAX = 12
    private const val KEEP_MS = 30L * 60 * 1000
    private val last = HashMap<String, Pair<Long, List<YtItem>>>()

    /** The row last shown for [seedId] (kept for half an hour, only when it had cards). */
    @Synchronized fun lastFor(seedId: String, music: Boolean, now: Long = System.currentTimeMillis()): List<YtItem>? =
        last["$music:$seedId"]?.takeIf { now - it.first <= KEEP_MS && it.second.isNotEmpty() }?.second

    @Synchronized fun keep(seedId: String, music: Boolean, rows: List<YtItem>, now: Long = System.currentTimeMillis()) {
        if (rows.isEmpty()) return
        if (last.size > 8) last.clear()
        last["$music:$seedId"] = now to rows
    }

    /** Pure: the history entry a row follows (the latest of its kind, never a live stream). */
    fun seed(history: List<YtItem>, music: Boolean): YtItem? = history.firstOrNull { it.music == music && !it.live }

    /** Pure: what the row shows from the related list (no live streams, no repeats, not the seed itself). */
    fun shown(related: List<YtItem>, seedId: String?): List<YtItem> =
        related.filterNot { it.live || it.id == seedId }.distinctBy { it.id }.take(ROW_MAX)
}

/** Related videos (or songs) for the last one played; empty until YouTube history has one. */
@Composable
fun rememberYumixYouTube(music: Boolean): List<YtItem> {
    val context = LocalContext.current
    val history by YtHistory.items.collectAsState()
    val seed = YumixYouTube.seed(history, music)
    // r33 item 29: the last answer for this seed is shown at once when Yumix comes back (no row popping in later).
    var rows by remember { mutableStateOf(seed?.let { YumixYouTube.lastFor(it.id, music) }.orEmpty()) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { YtHistory.load(context) } }
    LaunchedEffect(seed?.id) {
        val s = seed ?: return@LaunchedEffect
        YumixYouTube.lastFor(s.id, music)?.let { rows = it; return@LaunchedEffect }
        rows = YumixYouTube.shown(runCatching { YouTube.related(context, s.id, music) }.getOrDefault(emptyList()), s.id)
        YumixYouTube.keep(s.id, music, rows)
    }
    return if (seed == null) emptyList() else rows
}

@Composable
fun YumixYouTubeRow(items: List<YtItem>, music: Boolean, onPlay: (YtItem, List<YtItem>) -> Unit, onSeeAll: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(if (music) "yumix_ytmusic" else "yumix_youtube")) {
        dev.asfakul.yumeiro.ui.components.YuSection(
            if (music) "音楽" else "映像",
            if (music) tr(R.string.on_youtube_music, "On YouTube Music") else tr(R.string.on_youtube, "On YouTube"),
            if (music) tr(R.string.because_of_what_you_played, "Because of what you played") else tr(R.string.because_of_what_you_watched, "Because of what you watched"),
            Modifier.padding(horizontal = 16.dp),
            action = if (onSeeAll != null) tr(R.string.see_all, "See all") else null,
            onAction = onSeeAll,
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            items(items, key = { (if (music) "ytm_" else "yt_") + it.id }) { yt ->
                dev.asfakul.yumeiro.ui.screens.home.YtCard(yt, square = music) { onPlay(yt, items) }
            }
        }
    }
}
