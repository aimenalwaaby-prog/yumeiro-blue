/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.data.music

import dev.asfakul.yumeiro.data.model.AudioTrack
import org.json.JSONArray
import org.json.JSONObject

/**
 * R35 item 1: the heart in the player and the song menu did nothing for songs that are not in the phone's
 * library (YouTube Music, Telegram, shared files). The liked id was saved, but the player only took the
 * heart from library copies, so it never filled, and the Favorites tab never listed the song.
 * Now the liked set is the source for every track, and songs outside the library are kept with their
 * details so Favorites can show and play them after a restart.
 */
object FavoriteLook {
    /** The track the player shows: the fresh library copy when there is one, with the heart from [favs]. */
    fun mark(t: AudioTrack, byId: Map<String, AudioTrack>, favs: Set<String>): AudioTrack {
        val base = byId[t.id] ?: t
        val fav = base.id in favs
        return if (base.isFavorite == fav) base else base.copy(isFavorite = fav)
    }

    /** Liked songs outside the library, newest first, without ones the library now has. */
    fun outside(saved: List<AudioTrack>, favs: Set<String>, libraryIds: Set<String>): List<AudioTrack> =
        saved.filter { it.id in favs && it.id !in libraryIds }.map { if (it.isFavorite) it else it.copy(isFavorite = true) }

    fun toJson(list: List<AudioTrack>): String = JSONArray().apply {
        list.forEach { t ->
            put(JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist).put("album", t.album)
                .put("durationMs", t.durationMs).put("uri", t.uri).put("art", t.albumArtUri ?: "")
                .put("folderName", t.folderName).put("folderPath", t.folderPath))
        }
    }.toString()

    fun fromJson(raw: String?): List<AudioTrack> = runCatching {
        val a = JSONArray(raw ?: return emptyList())
        (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                AudioTrack(id = o.getString("id"), title = o.optString("title"), artist = o.optString("artist"),
                    album = o.optString("album"), durationMs = o.optLong("durationMs"), uri = o.getString("uri"),
                    albumArtUri = o.optString("art").ifBlank { null }, isFavorite = true,
                    folderName = o.optString("folderName", "Music"), folderPath = o.optString("folderPath"))
            }.getOrNull()
        }
    }.getOrElse { emptyList() }
}
