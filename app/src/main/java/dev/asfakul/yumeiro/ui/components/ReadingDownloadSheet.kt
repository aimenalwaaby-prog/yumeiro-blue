/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.reading.ReadingDownloads

/**
 * r39 item 31: the "Download" sheet of a manga or novel title page (Mihon / LNReader pattern: next chapter, next 5,
 * 10, 25, unread, all), plus "Stop downloads" while some wait and "Remove downloads" when some are saved.
 * [count] gives how many chapters a choice would add (a choice that adds nothing is shown disabled).
 */
@Composable
fun ReadingDownloadSheet(
    open: Boolean, title: String?, savedCount: Int, waiting: Int,
    count: (ReadingDownloads.Choice) -> Int,
    onPick: (ReadingDownloads.Choice) -> Unit, onStop: () -> Unit, onRemoveAll: () -> Unit, onDismiss: () -> Unit,
) {
    YuMenu(expanded = open, onDismissRequest = onDismiss, title = title, modifier = Modifier.testTag("reading_dl_sheet")) {
        ReadingDownloads.Choice.entries.forEach { c ->
            val n = count(c)
            val label = when (c) {
                ReadingDownloads.Choice.NEXT_1 -> tr(R.string.rd_next_1, "Next chapter")
                ReadingDownloads.Choice.UNREAD -> tr(R.string.rd_unread, "Unread chapters")
                ReadingDownloads.Choice.ALL -> tr(R.string.rd_all, "All chapters")
                else -> tr(R.string.rd_next_n, "Next %1\$d chapters", c.count)
            }
            YuMenuItem(
                text = { Text(if (n > 0) "$label · $n" else label) },
                leadingIcon = { Icon(Icons.Default.Download, null) },
                enabled = n > 0,
                onClick = { onPick(c); onDismiss() }, modifier = Modifier.testTag("reading_dl_${c.name.lowercase()}"),
            )
        }
        if (waiting > 0) YuMenuItem(
            text = { Text(tr(R.string.rd_stop, "Stop downloads · %1\$d waiting", waiting)) },
            leadingIcon = { Icon(Icons.Default.Close, null) },
            onClick = { onStop(); onDismiss() }, modifier = Modifier.testTag("reading_dl_stop"),
        )
        if (savedCount > 0) YuMenuItem(
            text = { Text(tr(R.string.rd_remove_all, "Remove %1\$d saved chapters", savedCount)) },
            leadingIcon = { Icon(Icons.Default.DeleteOutline, null) },
            onClick = { onRemoveAll(); onDismiss() }, modifier = Modifier.testTag("reading_dl_remove_all"),
        )
    }
}

/** The title-bar button that opens [ReadingDownloadSheet]: filled when chapters are saved. */
@Composable
fun ReadingDownloadButton(saved: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick, modifier = Modifier.testTag("reading_dl_open")) {
        Icon(if (saved) Icons.Default.DownloadForOffline else Icons.Default.Download, tr(R.string.rd_download, "Download chapters"),
            tint = if (saved) dev.asfakul.yumeiro.ui.theme.SpotifyGreen else dev.asfakul.yumeiro.ui.theme.TextPrimary)
    }
}
