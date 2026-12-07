/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.anticipation

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSubtitle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * r37 item 16: the next-episode vault. The links (and subtitles) the Anticipation Engine found for the next
 * episodes are kept on disk per profile for [KEEP_MS] (7 days), so the next episode starts from them after the
 * app was closed, the phone restarted or the network dropped. Like the Websites Vault: a small file of saved
 * links. A link that no longer plays falls to the session's normal search (its failover), never to an error.
 *
 * One entry per episode, newest wins; at most [MAX_PER_SERIES] per series (the rolling window of three plus
 * the one just taken back by Previous) and [MAX_ENTRIES] in all. Pure data side ([VaultData]) is unit-tested.
 */
@Serializable
data class VaultData(val entries: Map<String, Entry> = emptyMap()) {
    @Serializable data class Track(val url: String, val headers: Map<String, String> = emptyMap())
    @Serializable data class Link(
        val name: String, val source: String, val url: String, val referer: String? = null, val quality: Int = 0,
        val hls: Boolean = false, val dash: Boolean = false, val headers: Map<String, String> = emptyMap(),
        val audio: List<Track> = emptyList(), val via: String? = null,
    )
    @Serializable data class Sub(val language: String, val url: String, val headers: Map<String, String> = emptyMap())
    @Serializable data class Entry(
        val key: String, val series: String, val links: List<Link>, val subs: List<Sub> = emptyList(),
        val others: List<String> = emptyList(), val ownHad: Boolean = true, val at: Long,
    )

    fun put(e: Entry): VaultData {
        val all = entries + (e.key to e)
        // The series' newest entries only, then the newest overall.
        val series = all.values.filter { it.series == e.series }.sortedByDescending { it.at }
        val drop = series.drop(MAX_PER_SERIES).map { it.key }.toSet()
        val kept = all.filterKeys { it !in drop }
        return VaultData(if (kept.size <= MAX_ENTRIES) kept else kept.values.sortedByDescending { it.at }.take(MAX_ENTRIES).associateBy { it.key })
    }

    fun get(key: String, now: Long): Entry? = entries[key]?.takeIf { usable(it.at, now) }
    fun remove(key: String): VaultData = if (key in entries) VaultData(entries - key) else this
    fun cleaned(now: Long): VaultData = entries.filterValues { usable(it.at, now) }.let { if (it.size == entries.size) this else VaultData(it) }

    companion object {
        /** The owner's rule: stream links are kept at least, and at most, 7 days. */
        const val KEEP_MS = 7L * 24 * 60 * 60_000L
        const val MAX_PER_SERIES = 4
        const val MAX_ENTRIES = 120
        fun usable(at: Long, now: Long) = at > 0 && now - at in 0 until KEEP_MS

        fun of(p: Anticipator.Prepared, series: String): Entry = Entry(
            key = p.key, series = series,
            links = p.links.map { l -> Link(l.name, l.source, l.url, l.referer, l.quality, l.isHls, l.isDash, l.headers, l.audioTracks.map { Track(it.first, it.second) }, l.via) },
            subs = p.subtitles.filter { !it.auto }.map { Sub(it.language, it.url, it.headers) },
            others = p.others, ownHad = p.ownHad, at = p.at,
        )

        fun prepared(e: Entry): Anticipator.Prepared = Anticipator.Prepared(
            key = e.key,
            links = e.links.map { l -> OnlineLink(l.name, l.source, l.url, l.referer, l.quality, l.hls, l.dash, l.headers, null, l.audio.map { it.url to it.headers }, l.via) },
            subtitles = e.subs.map { OnlineSubtitle(it.language, it.url, it.headers) },
            others = e.others, ownHad = e.ownHad, at = e.at,
        )
    }
}

/** The file side: `next_vault.json` in the open profile's folder, written whole (temp file, then rename). */
object NextVault {
    const val FILE = "next_vault.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Any()
    private var profile: String? = null
    private var data = VaultData()

    fun read(file: File): VaultData = runCatching { if (file.isFile) json.decodeFromString(VaultData.serializer(), file.readText()) else VaultData() }.getOrDefault(VaultData())

    private fun write(file: File, d: VaultData) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "$FILE.tmp")
            tmp.writeText(json.encodeToString(VaultData.serializer(), d))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    private fun fileOf(context: Context) = dev.asfakul.yumeiro.profiles.Profiles.file(context, FILE)

    /** The open profile's vault (read once per profile; a small file). */
    private fun current(context: Context): VaultData {
        val id = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
        if (profile != id) { profile = id; data = read(fileOf(context)).cleaned(System.currentTimeMillis()) }
        return data
    }

    // Writes go to one background thread (Play takes an entry on the main thread); a newer copy replaces one
    // not yet written.
    private val pending = java.util.concurrent.atomic.AtomicReference<Pair<File, VaultData>?>(null)
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "yu-next-vault").apply { isDaemon = true } }

    private fun change(context: Context, f: (VaultData) -> VaultData) {
        val before = current(context)
        val after = f(before)
        if (after == before) return
        data = after
        if (pending.getAndSet(fileOf(context) to after) != null) return
        writer.execute { pending.getAndSet(null)?.let { (file, d) -> write(file, d) } }
    }

    /** Blocks until queued writes are on disk (tests). */
    fun flush() { runCatching { writer.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS) } }

    /** Loads the open profile's vault ahead of the first Play (call off the main thread). */
    fun warm(context: Context) = synchronized(lock) { change(context) { it.cleaned(System.currentTimeMillis()) } }

    fun put(context: Context, p: Anticipator.Prepared, series: String) = synchronized(lock) { change(context) { it.put(VaultData.of(p, series)) } }

    /** The kept links for this episode, if younger than 7 days (taken: used once). */
    fun take(context: Context, key: String, now: Long = System.currentTimeMillis()): Anticipator.Prepared? = synchronized(lock) {
        val e = current(context).get(key, now)
        change(context) { it.remove(key) }
        e?.let { VaultData.prepared(it) }
    }

    fun peek(context: Context, key: String, now: Long = System.currentTimeMillis()): VaultData.Entry? = synchronized(lock) { current(context).get(key, now) }

    /** "Prepare upcoming episodes" turned off: the open profile's kept links go too. */
    fun clear(context: Context) = synchronized(lock) { change(context) { VaultData() } }

    internal fun resetForTest() { flush(); synchronized(lock) { profile = null; data = VaultData() } }
}
