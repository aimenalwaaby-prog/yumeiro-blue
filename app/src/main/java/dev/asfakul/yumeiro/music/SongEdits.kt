/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.music

import android.content.Context
import dev.asfakul.yumeiro.data.model.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * r44 music ("Edit song"): the title, artist and album the user gave a song. Kept by Yumeiro and shown
 * everywhere the song appears in the music player (library, queue, player, notification); the song file
 * itself is never rewritten, so a device song stays as other apps see it. A blank field keeps the original.
 */
object SongEdits {
    data class Edit(val title: String = "", val artist: String = "", val album: String = "") {
        val empty get() = title.isBlank() && artist.isBlank() && album.isBlank()
    }

    private const val PREFS = "song_edits"
    private const val KEY = "edits_v1"

    private val _edits = MutableStateFlow<Map<String, Edit>>(emptyMap())
    val edits: StateFlow<Map<String, Edit>> = _edits.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads the saved edits once (call off the main thread). */
    fun load(context: Context) {
        if (loaded) return
        _edits.value = decode(prefs(context).getString(KEY, null))
        loaded = true
    }

    fun of(id: String): Edit? = _edits.value[id]

    /** Saves [edit] for the song [id]; an empty edit puts the original names back. */
    fun set(context: Context, id: String, edit: Edit) {
        load(context)
        val clean = Edit(edit.title.trim(), edit.artist.trim(), edit.album.trim())
        val next = if (clean.empty) _edits.value - id else _edits.value + (id to clean)
        _edits.value = next
        prefs(context).edit().putString(KEY, encode(next)).apply()
    }

    /** [track] with the user's names on it (unchanged when there is no edit). */
    fun apply(track: AudioTrack, edits: Map<String, Edit> = _edits.value): AudioTrack {
        val e = edits[track.id] ?: return track
        return track.copy(
            title = e.title.ifBlank { track.title },
            artist = e.artist.ifBlank { track.artist },
            album = e.album.ifBlank { track.album },
        )
    }

    internal fun encode(map: Map<String, Edit>): String = JSONObject().apply {
        map.forEach { (id, e) -> put(id, JSONObject().put("t", e.title).put("a", e.artist).put("al", e.album)) }
    }.toString()

    internal fun decode(raw: String?): Map<String, Edit> {
        if (raw.isNullOrBlank()) return emptyMap()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        return o.keys().asSequence().mapNotNull { id ->
            val e = o.optJSONObject(id) ?: return@mapNotNull null
            id to Edit(e.optString("t"), e.optString("a"), e.optString("al"))
        }.filterNot { it.second.empty }.toMap()
    }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() { _edits.value = emptyMap(); loaded = false }
}
