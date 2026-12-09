/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.RemoveDone
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr

/**
 * r36 B1 (#62-1): the long-press sheet of an episode or a chapter. "Mark as watched / read" or "Mark as not
 * watched / read", and "Mark up to here" for every earlier one (the way Zangetsu and AnymeX let you catch up a
 * long series in one step). [reading] picks the "read" wording. Shown while [title] is not null.
 */
@Composable
fun MarkProgressSheet(
    title: String?, done: Boolean, reading: Boolean, canMarkEarlier: Boolean,
    onMark: (Boolean) -> Unit, onMarkUpToHere: () -> Unit, onDismiss: () -> Unit,
) {
    YuMenu(expanded = title != null, onDismissRequest = onDismiss, title = title) {
        if (!done) YuMenuItem(
            text = { Text(if (reading) tr(R.string.mark_as_read, "Mark as read") else tr(R.string.mark_as_watched, "Mark as watched")) },
            leadingIcon = { Icon(Icons.Default.CheckCircle, null) },
            onClick = { onMark(true); onDismiss() }, modifier = Modifier.testTag("mark_done"),
        ) else YuMenuItem(
            text = { Text(if (reading) tr(R.string.mark_as_unread, "Mark as not read") else tr(R.string.mark_as_unwatched, "Mark as not watched")) },
            leadingIcon = { Icon(Icons.Default.RemoveDone, null) },
            onClick = { onMark(false); onDismiss() }, modifier = Modifier.testTag("mark_undone"),
        )
        if (canMarkEarlier) YuMenuItem(
            text = { Text(if (reading) tr(R.string.mark_read_up_to_here, "Mark as read up to here") else tr(R.string.mark_watched_up_to_here, "Mark as watched up to here")) },
            leadingIcon = { Icon(Icons.Default.DoneAll, null) },
            onClick = { onMarkUpToHere(); onDismiss() }, modifier = Modifier.testTag("mark_up_to_here"),
        )
    }
}
