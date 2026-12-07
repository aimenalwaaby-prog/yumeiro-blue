/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.library

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/**
 * r39 item 42: the person's own note on a title (video, manga or novel), shown on its page online and offline.
 * Kept on the phone in the profile's folder (`title_notes.json`); never sent anywhere. Keys as in [TitleArt].
 */
object TitleNotes {
    private const val TAG = "TitleNotes"
    private const val FILE = "title_notes.json"
    const val MAX_CHARS = 4000

    private val _notes = MutableStateFlow<Map<String, String>>(emptyMap())
    val notes: StateFlow<Map<String, String>> = _notes.asStateFlow()
    @Volatile private var loadedFor: String? = null

    private fun file(c: Context): File = dev.asfakul.yumeiro.profiles.Profiles.file(c.applicationContext, FILE)

    /** Reads the profile's notes once (again after a profile switch). Small file; fine on any thread. */
    fun ensureLoaded(c: Context) {
        val f = file(c)
        if (loadedFor == f.path) return
        synchronized(this) {
            if (loadedFor == f.path) return
            _notes.value = runCatching { if (f.isFile) decode(f.readText()) else emptyMap() }.getOrElse { Log.w(TAG, "read", it); emptyMap() }
            loadedFor = f.path
        }
    }

    fun get(c: Context, key: String): String? { ensureLoaded(c); return _notes.value[key] }

    /** Saves [text] for [key] (blank removes the note). */
    fun set(c: Context, key: String, text: String) {
        ensureLoaded(c)
        val t = clean(text)
        val next = if (t.isEmpty()) _notes.value - key else _notes.value + (key to t)
        if (next == _notes.value) return
        _notes.value = next
        runCatching {
            val f = file(c); f.parentFile?.mkdirs()
            val tmp = File(f.path + ".part"); tmp.writeText(encode(next))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }.onFailure { Log.w(TAG, "save", it) }
    }

    internal fun clean(text: String): String = text.replace("\r\n", "\n").trim().take(MAX_CHARS)
    internal fun encode(m: Map<String, String>): String = JSONObject(m as Map<*, *>).toString()
    internal fun decode(s: String): Map<String, String> = JSONObject(s).let { o -> o.keys().asSequence().associateWith { o.optString(it) }.filterValues { it.isNotBlank() } }

    internal fun resetForTests() { _notes.value = emptyMap(); loadedFor = null }
}
