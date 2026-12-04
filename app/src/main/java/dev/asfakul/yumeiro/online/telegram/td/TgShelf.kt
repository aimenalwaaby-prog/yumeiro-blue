/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import android.content.Context
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * r31 §11 (group I): what the rebuilt Telegram page shows beyond the raw chat list. All of it is Yumeiro's own,
 * stored per profile in SharedPreferences (small: ids and titles, never message text or files).
 *
 * - [Favorites]: chats the user starred ("which chats have your videos"); Home shows their newest videos.
 * - [Watched]: the last Telegram videos played, so Home has Continue watching and the player resumes them (the
 *   stable id is [playId], not the local stream URL, which changes every run).
 * - [Episode]: "S02E04", "2x04", "Season 2 Episode 4", "EP 05" in a file name or caption.
 * - [Match]: search matched word by word (any order, accents and case ignored).
 */
object TgShelf {
    /** The player id for a Telegram video: stable across runs, so resume and history work. */
    fun playId(chatId: Long, messageId: Long): String = "tg:$chatId:$messageId"

    private fun prefs(context: Context) =
        context.getSharedPreferences(Profiles.prefsName(context, "telegram_shelf"), Context.MODE_PRIVATE)

    object Favorites {
        private val _ids = MutableStateFlow<List<Long>>(emptyList())
        val ids: StateFlow<List<Long>> = _ids.asStateFlow()
        @Volatile private var loadedFor: String? = null

        fun load(context: Context) {
            val name = Profiles.prefsName(context, "telegram_shelf")
            if (loadedFor == name) return
            loadedFor = name
            _ids.value = parse(prefs(context).getString("favorites", null))
        }

        fun isFavorite(id: Long): Boolean = id in _ids.value

        /** Starred chats come first in [ids] order (newest star last). Returns the new state. */
        fun toggle(context: Context, id: Long): Boolean {
            load(context)
            val now = toggled(_ids.value, id)
            _ids.value = now
            prefs(context).edit().putString("favorites", now.joinToString(",")).apply()
            return id in now
        }

        internal fun toggled(ids: List<Long>, id: Long, max: Int = 60): List<Long> =
            if (id in ids) ids - id else (ids + id).takeLast(max)

        internal fun parse(raw: String?): List<Long> = raw.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()
    }

    @Serializable
    data class Entry(
        val chatId: Long,
        val messageId: Long,
        val title: String,
        val chatTitle: String = "",
        val thumbFileId: Int = 0,
        val durationSec: Int = 0,
        val height: Int = 0,
        val audio: Boolean = false,
        val at: Long = 0,
    ) {
        val id: String get() = playId(chatId, messageId)
    }

    object Watched {
        const val MAX = 40
        private val _entries = MutableStateFlow<List<Entry>>(emptyList())
        /** Newest first. */
        val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
        @Volatile private var loadedFor: String? = null
        private val codec = ListSerializer(Entry.serializer())

        fun load(context: Context) {
            val name = Profiles.prefsName(context, "telegram_shelf")
            if (loadedFor == name) return
            loadedFor = name
            _entries.value = runCatching { TdJson.decodeFromString(codec, prefs(context).getString("watched", null) ?: "[]") }.getOrDefault(emptyList())
        }

        fun record(context: Context, e: Entry) {
            load(context)
            val now = recorded(_entries.value, e)
            _entries.value = now
            prefs(context).edit().putString("watched", TdJson.encodeToString(codec, now)).apply()
        }

        fun forget(context: Context, id: String) {
            load(context)
            val now = _entries.value.filter { it.id != id }
            _entries.value = now
            prefs(context).edit().putString("watched", TdJson.encodeToString(codec, now)).apply()
        }

        internal fun recorded(list: List<Entry>, e: Entry, max: Int = MAX): List<Entry> =
            (listOf(e) + list.filter { it.id != e.id }).take(max)
    }

    data class Ep(val season: Int, val episode: Int) {
        val label: String get() = if (season > 0) "S%02dE%02d".format(season, episode) else "EP %02d".format(episode)
    }

    object Episode {
        private val SXE = Regex("""(?i)\bS(\d{1,2})\s*[ ._-]?\s*E(\d{1,4})\b""")
        private val NXN = Regex("""(?i)\b(\d{1,2})x(\d{1,3})\b""")
        private val WORDS = Regex("""(?i)\bseason\s*(\d{1,2})\D{0,6}episode\s*(\d{1,4})\b""")
        private val EP = Regex("""(?i)\b(?:ep|episode|e)\s*[._-]?\s*(\d{1,4})\b""")

        fun parse(text: String): Ep? {
            val t = text.replace('_', ' ')
            SXE.find(t)?.let { return Ep(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            WORDS.find(t)?.let { return Ep(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            NXN.find(t)?.let { m -> val s = m.groupValues[1].toInt(); val e = m.groupValues[2].toInt(); if (s in 1..40 && e > 0) return Ep(s, e) }
            EP.find(t)?.let { return Ep(0, it.groupValues[1].toInt()) }
            return null
        }
    }

    object Match {
        private val MARKS = Regex("""\p{Mn}+""")
        private val SPLIT = Regex("""[^\p{L}\p{N}]+""")

        fun fold(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(MARKS, "")

        /** Every typed word appears somewhere in [text] (any order). Blank query matches all. */
        fun matches(query: String, text: String): Boolean {
            val words = fold(query).split(SPLIT).filter { it.isNotBlank() }
            if (words.isEmpty()) return true
            val hay = fold(text)
            return words.all { it in hay }
        }
    }

    /** Chat titles with their newest videos merged newest first, at most [max]. */
    fun newest(pages: List<List<TgVideo>>, max: Int = 24): List<TgVideo> =
        pages.flatten().filter { !it.audio }.sortedByDescending { it.date }.distinctBy { it.chatId to it.messageId }.take(max)

}
