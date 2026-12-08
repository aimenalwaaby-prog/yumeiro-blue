/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.music

import dev.asfakul.yumeiro.data.model.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r44 music: a long-press on a YouTube Music song (Home, search, a playlist, the speed dial) opens the same
 * song sheet as a device song (play next, queue, playlist, pin to speed dial, download, edit, ringtone).
 * Screens without the music view model ask here; the app shell opens the sheet.
 */
object MusicActions {
    private val _request = MutableStateFlow<AudioTrack?>(null)
    val request: StateFlow<AudioTrack?> = _request.asStateFlow()

    fun open(track: AudioTrack) { _request.value = track }
    fun taken() { _request.value = null }
}
