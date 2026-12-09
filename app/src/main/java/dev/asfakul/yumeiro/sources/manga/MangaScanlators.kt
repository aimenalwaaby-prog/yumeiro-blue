/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/**
 * r44 (message 17, manga 1): scanlation group choice. A source often lists the same chapter once per group; the
 * person hides the groups they don't want for this title, and the chapter list, Continue / Start reading and the
 * reader's Previous / Next only use the groups left. Kept per title on the phone.
 */
object MangaScanlators {
    private const val PREFS = "manga_scanlators_v1"
    private val _changes = MutableStateFlow(0)
    /** Bumps when a title's choice changes (screens re-read it). */
    val changes: StateFlow<Int> get() = _changes

    /** Chapters with no group name are listed under this one. */
    const val NONE = ""

    private fun key(providerId: String, mangaUrl: String) = "$providerId|$mangaUrl"

    /** The groups in [chapters] with how many chapters each has, most chapters first. Pure. */
    fun groups(chapters: List<MangaChapter>): List<Pair<String, Int>> =
        chapters.groupingBy { it.scanlator?.trim().orEmpty() }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })

    /** The chapters of the groups not hidden; [keepUrl] (the open chapter) always stays. Nothing hidden = all. Pure. */
    fun filter(chapters: List<MangaChapter>, hidden: Set<String>, keepUrl: String? = null): List<MangaChapter> =
        if (hidden.isEmpty()) chapters else chapters.filter { it.url == keepUrl || it.scanlator?.trim().orEmpty() !in hidden }

    fun hidden(context: Context, providerId: String, mangaUrl: String): Set<String> =
        context.getSharedPreferences(PREFS, 0).getString(key(providerId, mangaUrl), null)?.let { s ->
            runCatching { JSONArray(s).let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } }.getOrNull()
        }.orEmpty()

    fun setHidden(context: Context, providerId: String, mangaUrl: String, hidden: Set<String>) {
        context.getSharedPreferences(PREFS, 0).edit().apply {
            if (hidden.isEmpty()) remove(key(providerId, mangaUrl)) else putString(key(providerId, mangaUrl), JSONArray(hidden.sorted()).toString())
        }.apply()
        _changes.value++
    }
}
