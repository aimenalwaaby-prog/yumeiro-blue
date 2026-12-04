/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * R28-26: which servers of an extension actually played (first frame) and which failed, kept across restarts.
 * The link list puts servers that worked before ahead of untried ones, and servers that keep failing behind
 * them, so Play starts on a known-good server instead of retrying a dead one first. Small and bounded:
 * [MAX_APIS] extensions × [MAX_NAMES] server names, one tiny preferences entry.
 */
object ServerMemory {
    private const val FILE = "yumeiro_server_memory"
    private const val KEY = "v1"
    private const val MAX_APIS = 60
    private const val MAX_NAMES = 8
    private const val MAX_SCORE = 5
    private const val MIN_SCORE = -4

    private val scores = ConcurrentHashMap<String, LinkedHashMap<String, Int>>()
    @Volatile private var loaded = false
    private val qualityNoise = Regex("""\b\d{3,4}p\b|\[.*?]|\(.*?\)""")

    /** The server's name as the list shows it; extensions add the quality ("Vidplay 1080p"), which is ignored. */
    internal fun nameOf(link: OnlineLink): String = link.name.replace(qualityNoise, "").trim().lowercase().ifEmpty { link.source.lowercase() }

    /** −1 (failed before), 0 (unknown) or 1 (played before) for [link] of [api]. */
    fun bucket(api: String, link: OnlineLink): Int = (scores[api]?.get(nameOf(link)) ?: 0).coerceIn(-1, 1)

    fun played(context: Context, api: String, link: OnlineLink) = bump(context, api, nameOf(link), +2)
    fun failed(context: Context, api: String, link: OnlineLink) = bump(context, api, nameOf(link), -1)

    @Synchronized private fun bump(context: Context, api: String, name: String, by: Int) {
        if (api.isBlank() || name.isBlank()) return
        ensureLoaded(context)
        val m = scores.getOrPut(api) { LinkedHashMap() }
        synchronized(m) {
            val v = ((m.remove(name) ?: 0) + by).coerceIn(MIN_SCORE, MAX_SCORE)
            m[name] = v // most recent last
            while (m.size > MAX_NAMES) m.remove(m.keys.first())
        }
        while (scores.size > MAX_APIS) scores.keys.firstOrNull { it != api }?.let { scores.remove(it) } ?: break
        save(context)
    }

    @Synchronized fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return
        runCatching {
            val o = JSONObject(raw)
            o.keys().forEach { api ->
                val inner = o.getJSONObject(api)
                val m = LinkedHashMap<String, Int>()
                inner.keys().forEach { n -> m[n] = inner.optInt(n) }
                scores[api] = m
            }
        }
    }

    private fun save(context: Context) {
        val o = JSONObject()
        scores.forEach { (api, m) -> o.put(api, JSONObject(synchronized(m) { m.toMap() })) }
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, o.toString()).apply()
    }

    internal fun resetForTest() { scores.clear(); loaded = true }
}
