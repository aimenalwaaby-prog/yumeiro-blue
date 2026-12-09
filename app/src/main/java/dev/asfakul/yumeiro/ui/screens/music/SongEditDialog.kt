/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.music.SongEdits
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/**
 * r44 music ("Edit song"): new title, artist and album for a song. Saved by Yumeiro (the file is not
 * rewritten). "Original names" removes the edit. A blank title keeps the song's own title.
 */
@Composable
fun SongEditDialog(track: AudioTrack, onSave: (SongEdits.Edit) -> Unit, onDismiss: () -> Unit) {
    var title by rememberSaveable(track.id) { mutableStateOf(track.title) }
    var artist by rememberSaveable(track.id) { mutableStateOf(track.artist) }
    var album by rememberSaveable(track.id) { mutableStateOf(track.album) }
    val edited = remember(track.id) { SongEdits.of(track.id) != null }
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SpotifyGreen, unfocusedBorderColor = DarkOutline, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary,
        focusedLabelColor = SpotifyGreen, unfocusedLabelColor = TextTertiary,
    )
    TsukiDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("song_edit_dialog"),
        title = { Text(tr(R.string.se_edit, "Edit song"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(R.string.se_note, "Shown everywhere in Music. The song file is not changed."), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(title, { title = it.take(200) }, singleLine = true, colors = colors,
                    label = { Text(tr(R.string.se_title, "Title")) }, modifier = Modifier.fillMaxWidth().testTag("song_edit_title"))
                OutlinedTextField(artist, { artist = it.take(200) }, singleLine = true, colors = colors,
                    label = { Text(tr(R.string.se_artist, "Artist")) }, modifier = Modifier.fillMaxWidth().testTag("song_edit_artist"))
                OutlinedTextField(album, { album = it.take(200) }, singleLine = true, colors = colors,
                    label = { Text(tr(R.string.se_album, "Album")) }, modifier = Modifier.fillMaxWidth().testTag("song_edit_album"))
                if (edited) TextButton(onClick = { onSave(SongEdits.Edit()); onDismiss() }, modifier = Modifier.testTag("song_edit_reset")) {
                    Text(tr(R.string.se_reset, "Original names"), color = TextSecondary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(SongEdits.Edit(title, artist, album)); onDismiss() }, modifier = Modifier.testTag("song_edit_save")) {
                Text(tr(R.string.save, "Save"), color = SpotifyGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel, "Cancel"), color = TextSecondary) } },
    )
}
