/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import dev.asfakul.yumeiro.stream.local.ByteSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.io.RandomAccessFile

/**
 * F-02 / ADR-052: a Telegram video as a [ByteSource] for [dev.asfakul.yumeiro.stream.local.LocalStreamServer].
 * A read asks TDLib (`downloadFile`, priority 32, from the read position, no limit) only when the position is outside
 * the part TDLib is already fetching, then sleeps on the client's file lock until an `updateFile` brings bytes
 * (event-driven, no timer polling). The file TDLib writes is read directly; nothing is copied.
 * Runs on the local server's threads, never on the main thread.
 *
 * r34 item 4: a play source ([window] > 0) asks TDLib for a bounded window ahead of the read position (like Hikari's
 * 64 MB read-ahead; ours is [window]) and tops it up when the player gets within [lowWater] of its end, instead of
 * asking for the whole rest of the file (`limit 0`). Stopping or leaving the player therefore leaves at most one
 * window on disk, and [TgAccounts.released] deletes that too. Downloads use window 0 (the whole file).
 *
 * r34 item 29 (studied from how TMPlayer starts Telegram videos, our own code): the player reads far from where it
 * plays all the time (an MP4's moov or an MKV's Cues at the end of the file, index lookups). Such a read used to aim
 * TDLib's one download there with a full [window], so the first frame waited for 32 MB at the far end. A read far
 * past the main window is now a small [PROBE_BYTES] fetch ([planAt]), the main download goes back to the playhead
 * on the next read there, and a reader that keeps going past [PROMOTE_AFTER] probes was a real seek: it gets the
 * window from there.
 */
class TdFileSource(
    private val client: TdClient,
    fileId: Int,
    override val length: Long,
    override val mimeType: String,
    private val waitMs: Long = 25_000,
    /** A read this far ahead of what TDLib has is still "on the way": no new request (avoids restart thrash). */
    private val aheadBytes: Long = 4L * 1024 * 1024,
    /**
     * R28 item 50: reads the post again and returns its file object (a fresh file reference / id), for when TDLib
     * refuses the old one (FILE_REFERENCE_EXPIRED, or the file can no longer be downloaded). Tried once per source.
     */
    private val refresh: (suspend () -> JsonObject?)? = null,
    /** r34 item 4: bytes TDLib fetches ahead of the read position; 0 = the whole rest of the file (downloads). */
    val window: Long = 0L,
    private val lowWater: Long = 12L * 1024 * 1024,
) : ByteSource {
    /** r34 item 4: when the player last read from this source (monotonic ms); a released link waits for quiet. */
    @Volatile var lastReadAt: Long = System.nanoTime() / 1_000_000
        private set
    @Volatile var fileId: Int = fileId
        private set
    @Volatile private var repaired = false
    /** The last error TDLib gave for this file (shown to the person if nothing can be read). */
    @Volatile var lastError: String? = null
        private set
    private val fileGuard = Any()
    private var raf: RandomAccessFile? = null
    private var rafPath = ""
    @Volatile private var askedAt = Long.MIN_VALUE
    /** R28-05: the newest connection's number; only it may move TDLib's single download cursor. */
    private val newest = java.util.concurrent.atomic.AtomicLong(0)
    private val mine = ThreadLocal<Long>()

    override fun begin(start: Long) { mine.set(newest.incrementAndGet()) }

    /** A connection the player already replaced (it seeked or reopened) but whose thread is still waiting here. */
    private fun superseded(): Boolean = mine.get()?.let { it < newest.get() } ?: false

    // Not synchronized as a whole: a player that left a connection waiting must not block its next one.
    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= length) return -1
        lastReadAt = System.nanoTime() / 1_000_000
        var deadline = System.currentTimeMillis() + waitMs
        while (true) {
            if (client.closed) throw IOException("Telegram is closed")
            val f = client.file(fileId)
            var ready = if (f != null) readyFrom(f, position) else 0L
            // R28 item 50: TDLib keeps every part it ever fetched, but the file object only describes the part it is
            // fetching now. Ask it what is on disk at this place before moving its cursor (moov-at-end files read
            // the end, then the start again: the start is already there and must not be fetched a second time).
            if (ready <= 0 && f != null && hasDisk(f) && !onTheWay(f, position)) ready = prefixAt(position)
            if (ready > 0) {
                val path = f!!.obj("local")?.str("path").orEmpty()
                if (path.isNotEmpty()) {
                    if (window > 0 && !superseded()) topUp(f, position)
                    return readFile(path, position, buffer, offset, minOf(count.toLong(), ready).toInt())
                }
            }
            // R28-05: an abandoned connection must not pull the download back to its old place (that starved the
            // player's new connection: moov-at-end files stayed on "Reading video details…"); it just ends.
            if (superseded()) {
                if (System.currentTimeMillis() > deadline - waitMs + SUPERSEDED_GRACE_MS) throw IOException("Superseded by a newer request")
            } else if (f == null || !onTheWay(f, position)) request(position)
            if (System.currentTimeMillis() > deadline) {
                // R28 item 50: nothing came at all: the file object may be stale; read the post again once.
                if (!superseded() && repair()) { deadline = System.currentTimeMillis() + waitMs; request(position); continue }
                throw IOException(lastError ?: "Telegram didn't send this part in time")
            }
            synchronized(client.fileLock) { client.fileLock.wait(400) }
        }
    }

    /**
     * R35 item 6 (like TMPlayer's tap-and-play): TDLib starts fetching the file the moment Play publishes its link,
     * while the player is still being built, instead of on the player's first read. Nothing happens when a read
     * already asked.
     */
    fun warm(position: Long = 0L) {
        if (askedAt != Long.MIN_VALUE || length <= 0L || client.closed) return
        runCatching { request(position.coerceIn(0L, length - 1)) }
    }

    /** Bytes TDLib has on disk from [position] on, wherever its cursor is (0 when it can't say). */
    private fun prefixAt(position: Long): Long {
        if (!prefixWorks) return 0L
        return runCatching {
            runBlocking { client.call("getFileDownloadedPrefixSize", timeoutMs = 3_000) { put("file_id", fileId); put("offset", position) } }.long("size")
        }.getOrElse { e ->
            // No answer at all: stop asking (a TDLib build without it must not slow every read by the timeout).
            if (e is kotlinx.coroutines.TimeoutCancellationException) prefixWorks = false
            0L
        }.coerceIn(0L, (length - position).coerceAtLeast(0L))
    }
    @Volatile private var prefixWorks = true

    private fun hasDisk(f: JsonObject): Boolean = f.obj("local")?.str("path").orEmpty().isNotEmpty()

    /** r34 item 29: end of the last main window asked for (-1 before the first), and the probe run past it. */
    @Volatile private var mainEnd = -1L
    @Volatile private var probeEnd = -1L
    @Volatile private var probeRun = 0

    private fun request(position: Long) {
        askedAt = position
        val plan = planAt(position, length, window, mainEnd, probeEnd, probeRun)
        if (plan.probe) { probeRun = if (position == probeEnd) probeRun + 1 else 1; probeEnd = position + plan.limit }
        else { if (window > 0) mainEnd = position + plan.limit; probeRun = 0; probeEnd = -1L }
        ask(position, plan.limit)
    }

    private fun ask(position: Long, limit: Long) {
        val f = runCatching {
            runBlocking {
                client.call("downloadFile") {
                    put("file_id", fileId); put("priority", 32); put("offset", position); put("limit", limit); put("synchronous", false)
                }
            }
        }.getOrElse { e ->
            lastError = TgAuth.errorText(e)
            // R28 item 50: an old file reference (the post was edited, or the reference expired) is mended once by
            // reading the post again; the new file object replaces the old id for this and every later read.
            if (repair()) return request(position)
            throw IOException(lastError)
        }
        if (f.obj("local")?.bool("can_be_downloaded") == false && readyFrom(f, position) <= 0 && repair()) return request(position)
        // R28-05: TDLib's answer to downloadFile says where it is fetching now; it wins over an older object with a
        // longer prefix at offset 0, or onTheWay() never saw the new place and kept asking again every 400 ms.
        client.remember(f, authoritative = true)
    }

    /** r34 item 4: the window is nearly used up and TDLib stopped at its end: ask for the next one from there. */
    private fun topUp(f: JsonObject, position: Long) {
        // r34 item 29: only the main window is topped up; a probe (the file's index far away) stays small.
        if (mainEnd >= 0 && position > mainEnd) return
        val next = nextWindowAt(f, position, length, lowWater) ?: return
        if (askedAt == next) return
        runCatching { request(next) }
    }

    private fun onTheWay(f: JsonObject, position: Long): Boolean {
        val local = f.obj("local") ?: return false
        if (!local.bool("is_downloading_active")) return false
        val start = local.long("download_offset")
        val end = start + local.long("downloaded_prefix_size")
        return askedAt != Long.MIN_VALUE && position >= start && position <= end + aheadBytes
    }

    private fun readFile(path: String, position: Long, buffer: ByteArray, offset: Int, count: Int): Int = synchronized(fileGuard) {
        if (raf == null || rafPath != path) {
            runCatching { raf?.close() }
            raf = RandomAccessFile(path, "r"); rafPath = path
        }
        val r = raf!!
        r.seek(position)
        val n = r.read(buffer, offset, count)
        if (n < 0) throw IOException("Telegram's file is shorter than expected")
        n
    }

    /** One fresh read of the post per source; true when it gave a usable file to retry with. */
    private fun repair(): Boolean {
        if (repaired) return false
        repaired = true
        val fresh = refresh ?: return false
        val file = runCatching { runBlocking { fresh() } }.getOrNull() ?: return false
        val id = file.int("id").takeIf { it != 0 } ?: return false
        client.remember(file, authoritative = true)
        if (id != fileId) { synchronized(fileGuard) { runCatching { raf?.close() }; raf = null }; fileId = id }
        return true
    }

    override fun release(position: Long) {
        // Keep the file open for the next request of the same player; it closes with the source.
    }

    /** Its Telegram client still runs (a link to a closed client is never handed out again). */
    val alive: Boolean get() = !client.closed

    /** Closes the file handle only; TDLib keeps downloading for whoever else reads this file. */
    fun closeQuietly() { synchronized(fileGuard) { runCatching { raf?.close() }; raf = null } }

    fun close() {
        synchronized(fileGuard) { runCatching { raf?.close() }; raf = null }
        runCatching { client.send("cancelDownloadFile") { put("file_id", fileId); put("only_if_pending", false) } }
    }

    /** r34 item 29: what one TDLib request fetches ([limit] 0 = the rest of the file) and whether it is a probe. */
    data class Plan(val limit: Long, val probe: Boolean)

    companion object {
        private const val SUPERSEDED_GRACE_MS = 2_000L
        /** r34 item 4: what a play source keeps ahead of the player. */
        const val PLAY_WINDOW = 32L * 1024 * 1024
        /** r34 item 29: a read far from the playhead (a file's index) fetches this much, not a whole window. */
        const val PROBE_BYTES = 4L * 1024 * 1024
        /** r34 item 29: probes read straight through this many times were a seek; the next one gets the window. */
        const val PROMOTE_AFTER = 2

        /**
         * r34 item 29 (pure): how much TDLib fetches for a read at [position]. Downloads ([window] 0) take the rest
         * of the file. A play source takes its window, except far past the main window ([mainEnd] + [window]):
         * there a [PROBE_BYTES] probe, until the reader has read straight through [PROMOTE_AFTER] of them.
         */
        fun planAt(position: Long, length: Long, window: Long, mainEnd: Long, probeEnd: Long, probeRun: Int): Plan {
            val left = (length - position).coerceAtLeast(0L)
            if (window <= 0) return Plan(0L, false)
            val far = mainEnd >= 0 && position > mainEnd + window
            val seek = position == probeEnd && probeRun >= PROMOTE_AFTER
            return if (far && !seek) Plan(minOf(PROBE_BYTES, left), true) else Plan(minOf(window, left), false)
        }

        /**
         * r34 item 4 (pure): where the next window starts, or null. Only when TDLib is idle on this file (not
         * downloading, not complete), the read is inside the part it fetched, and fewer than [lowWater] bytes are left.
         */
        fun nextWindowAt(f: JsonObject, position: Long, length: Long, lowWater: Long): Long? {
            val local = f.obj("local") ?: return null
            if (local.bool("is_downloading_completed") || local.bool("is_downloading_active")) return null
            val start = local.long("download_offset")
            val end = start + local.long("downloaded_prefix_size")
            if (position < start || position >= end || end >= length) return null
            return if (end - position < lowWater) end else null
        }

        /** How many bytes from [position] are on disk, from TDLib's file object alone. */
        fun readyFrom(f: JsonObject, position: Long): Long {
            val local = f.obj("local") ?: return 0L
            val size = f.long("size").takeIf { it > 0 } ?: f.long("expected_size")
            if (local.bool("is_downloading_completed")) return (size - position).coerceAtLeast(0L)
            val start = local.long("download_offset")
            val end = start + local.long("downloaded_prefix_size")
            return if (position in start until end) end - position else 0L
        }
    }
}
