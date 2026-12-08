/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import android.content.Context
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.put
import java.io.File

/**
 * r31 §11 (group I): Yumeiro's own Telegram watch cache.
 *
 * The bug: a Telegram video plays while TDLib downloads it into `cacheDir/tg/<profile>`, and nothing ever removed it,
 * so every video watched stayed on the phone and the app's data kept growing.
 *
 * The rule (Yumeiro's, written for this app):
 * - Streaming keeps one video: the one playing now. When a new Telegram video starts, every other video that was
 *   only streamed is deleted through TDLib (`deleteFile`), so TDLib's own database stays right.
 * - A video that is being saved with Yumeiro's downloader is never deleted while it downloads. Its finished copy
 *   lives in Yumeiro's Downloads folder, so TDLib's copy is cleaned at the next sweep.
 * - When Telegram starts, a sweep deletes what the last run left and trims pictures, thumbnails and stickers under
 *   [PICTURE_CEILING_BYTES]. r44 N9 (owner, like Hikari): nothing streamed is kept once the video or the app is
 *   closed — the sweep no longer keeps the last video, the app's start empties the video folders on disk before
 *   TDLib opens ([purgeVideos]) and closing the app deletes them through TDLib ([dropStreamed]).
 * - The size is shown on the Telegram page and in Settings, with Clear.
 */
object TgCache {
    /** Pictures, thumbnails, stickers and the rest that is not a streamed video stay under this. */
    const val PICTURE_CEILING_BYTES = 192L * 1024 * 1024
    /** A picture not looked at for this long goes even under the ceiling. */
    const val PICTURE_TTL_SECONDS = 5 * 24 * 3600
    /** Nothing touched in the last hour is trimmed by the sweep (a page being browsed keeps its posters). */
    const val IMMUNITY_SECONDS = 3600
    /** At most this many streamed ids are remembered (older ones were long since deleted). */
    const val MAX_TRACKED = 400

    /** TDLib file types the picture trim may touch; streamed videos are governed by [Rules] instead. */
    val PICTURE_TYPES = listOf(
        "fileTypePhoto", "fileTypeThumbnail", "fileTypeProfilePhoto", "fileTypeSticker", "fileTypeAnimation",
        "fileTypeWallpaper", "fileTypeVideoNote", "fileTypeVoiceNote", "fileTypePhotoStory", "fileTypeVideoStory",
    )

    /** Pure decisions, unit tested without TDLib. */
    object Rules {
        /** What to delete when [playing] starts: every tracked id except it and what is in use. */
        fun evictOnPlay(tracked: List<Int>, playing: Int, inUse: Set<Int>): List<Int> =
            tracked.filter { it != playing && it !in inUse }.distinct()

        /** What the launch sweep deletes: everything tracked that is not in use (r44 N9: the last one too). */
        fun evictOnSweep(tracked: List<Int>, inUse: Set<Int>): List<Int> = tracked.filter { it !in inUse }.distinct()

        /** r44 N9: a link nobody has read for [quietMs] (the player really let go of it). */
        fun quiet(lastReadAt: Long, now: Long, quietMs: Long): Boolean = now - lastReadAt >= quietMs

        /** TDLib's folders that hold streamed video (pictures, thumbnails and stickers live in others). */
        val VIDEO_FOLDERS = listOf("videos", "documents", "video_notes", "temp")

        /** [tracked] with [id] moved to the end (newest), capped at [max]. */
        fun track(tracked: List<Int>, id: Int, max: Int = MAX_TRACKED): List<Int> =
            (tracked.filter { it != id } + id).takeLast(max)

        fun parse(raw: String?): List<Int> = raw.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }
        fun format(ids: List<Int>): String = ids.joinToString(",")

        /** "1.2 GB", "340 MB", "0 MB" (one decimal for GB only). */
        fun label(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0) else "${mb.toLong()} MB"
        }
    }

    private val lock = Mutex()

    private fun prefs(context: Context) =
        context.getSharedPreferences(Profiles.prefsName(context, "telegram_cache"), Context.MODE_PRIVATE)

    private fun tracked(context: Context): List<Int> = Rules.parse(prefs(context).getString("streamed", null))
    private fun save(context: Context, ids: List<Int>) { prefs(context).edit().putString("streamed", Rules.format(ids)).apply() }

    /** TDLib's files folder for the open profile (the same path [TgAccounts] gives TDLib). */
    fun filesDir(context: Context): File = TgAccounts.filesDirFor(context)

    /**
     * A Telegram video starts playing ([fileId]): remember it and delete every other streamed video that is not in
     * use. Runs off the main thread; a TDLib refusal is ignored (the next sweep tries again).
     */
    suspend fun claim(context: Context, client: TdClient, fileId: Int, inUse: Set<Int>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val before = tracked(context)
            val gone = Rules.evictOnPlay(before, fileId, inUse)
            gone.forEach { delete(client, it) }
            save(context, Rules.track(before.filter { it !in gone }, fileId))
        }
    }

    /** r34 item 4: the player is done with [fileId]: delete TDLib's copy now and stop tracking it. */
    suspend fun forget(context: Context, client: TdClient, fileId: Int) = withContext(Dispatchers.IO) {
        lock.withLock {
            delete(client, fileId)
            save(context, tracked(context).filter { it != fileId })
        }
    }

    /** Remembers [fileId] for the next sweep without deleting anything now (a download's TDLib copy). */
    suspend fun track(context: Context, fileId: Int) = withContext(Dispatchers.IO) {
        lock.withLock {
            val before = tracked(context)
            // Put it before the newest so the sweep's "keep the last video" never keeps a download copy instead.
            val rest = before.filter { it != fileId }
            save(context, (rest.dropLast(1) + fileId + rest.takeLast(1)).takeLast(MAX_TRACKED))
        }
    }

    /** Once per Telegram start (session Ready): what the last run left, then the picture trim. */
    suspend fun sweep(context: Context, client: TdClient, inUse: Set<Int>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val before = tracked(context)
            val gone = Rules.evictOnSweep(before, inUse)
            gone.forEach { delete(client, it) }
            save(context, before.filter { it !in gone })
            trimPictures(client, PICTURE_CEILING_BYTES, PICTURE_TTL_SECONDS, IMMUNITY_SECONDS)
        }
    }

    /**
     * The Clear button. With TDLib running, every streamed video not in use is deleted through it and pictures are
     * emptied; without it (Telegram not opened this run) the folder is emptied on disk and TDLib fetches again
     * whatever is played next. Returns the bytes freed.
     */
    suspend fun clear(context: Context, client: TdClient?, inUse: Set<Int>): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            val dir = filesDir(context)
            val before = sizeOf(dir)
            if (client != null && !client.closed) {
                val ids = tracked(context)
                ids.filter { it !in inUse }.forEach { delete(client, it) }
                save(context, ids.filter { it in inUse })
                trimPictures(client, 0, Int.MAX_VALUE, 0)
            } else {
                dir.listFiles()?.forEach { it.deleteRecursively() }
                save(context, emptyList())
            }
            (before - sizeOf(dir)).coerceAtLeast(0L)
        }
    }

    /**
     * r44 N9: empties the streamed-video folders of every profile under [tgRoot] (`cacheDir/tg`) on disk. Only while
     * TDLib is closed (the caller holds TgAccounts' lock with no session): TDLib sees the file missing next time and
     * fetches it again, as after Clear. Returns the bytes freed.
     */
    fun purgeVideos(tgRoot: File): Long {
        var freed = 0L
        tgRoot.listFiles()?.filter { it.isDirectory }?.forEach { profile ->
            Rules.VIDEO_FOLDERS.forEach { name ->
                File(profile, name).listFiles()?.forEach { f -> val n = sizeOf(f); if (f.deleteRecursively()) freed += n }
            }
        }
        return freed
    }

    /** r44 N9: the app is closing: every tracked streamed video not in [inUse] is deleted through TDLib now. */
    suspend fun dropStreamed(context: Context, client: TdClient, inUse: Set<Int>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val ids = tracked(context)
            ids.filter { it !in inUse }.forEach { delete(client, it) }
            save(context, ids.filter { it in inUse })
        }
    }

    /** Bytes in TDLib's files folder (videos, pictures, thumbnails). Cheap walk, IO thread. */
    suspend fun sizeBytes(context: Context): Long = withContext(Dispatchers.IO) { sizeOf(filesDir(context)) }

    internal fun sizeOf(f: File): Long = when {
        !f.exists() -> 0L
        f.isFile -> f.length()
        else -> f.listFiles()?.sumOf { sizeOf(it) } ?: 0L
    }

    private suspend fun delete(client: TdClient, fileId: Int) {
        if (client.closed) return
        runCatching { client.call("cancelDownloadFile", timeoutMs = 5_000) { put("file_id", fileId); put("only_if_pending", false) } }
        runCatching { client.call("deleteFile", timeoutMs = 10_000) { put("file_id", fileId) } }
    }

    private suspend fun trimPictures(client: TdClient, size: Long, ttl: Int, immunity: Int) {
        if (client.closed) return
        runCatching {
            client.call("optimizeStorage", timeoutMs = 60_000) {
                put("size", size); put("ttl", ttl); put("count", Int.MAX_VALUE); put("immunity_delay", immunity)
                put("file_types", JsonArray(PICTURE_TYPES.map { tdObject(it) }))
                put("chat_ids", JsonArray(emptyList())); put("exclude_chat_ids", JsonArray(emptyList()))
                put("return_deleted_file_statistics", false); put("chat_limit", 0)
            }
        }
    }
}
