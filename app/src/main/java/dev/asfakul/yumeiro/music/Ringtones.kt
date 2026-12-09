/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.music

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import dev.asfakul.yumeiro.data.model.AudioTrack
import java.io.File

/**
 * r44 music ("Set as ringtone"). A song on the phone becomes the phone's ringtone:
 *  - a device song (MediaStore) is used as it is;
 *  - a downloaded YouTube Music song is copied into Ringtones/Yumeiro first (the system cannot read files
 *    inside Yumeiro's own folder), once per song.
 * Changing the ringtone needs the "Modify system settings" permission, which the user grants on a system page.
 * A song that is only streamed has no file to ring with, so it is never offered.
 */
object Ringtones {
    private const val FOLDER = "Yumeiro"
    private val UNSAFE_NAME = Regex("[^A-Za-z0-9_-]")

    /** The phone file to ring with, or null when [track] is only streamed (or this is the TV app). */
    fun sourceOf(context: Context, track: AudioTrack): Uri? {
        if (dev.asfakul.yumeiro.Edition.isTv) return null
        if (track.uri.startsWith("content://media/")) return Uri.parse(track.uri)
        val yt = track.id.removePrefix("yt:").takeIf { track.id.startsWith("yt:") && it.isNotBlank() } ?: return null
        return dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongUri(context, yt)
    }

    fun canWrite(context: Context): Boolean = Settings.System.canWrite(context)

    /** Opens the system page where Yumeiro may be allowed to change the ringtone. */
    fun askPermission(context: Context) {
        val i = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    /** Android 9 needs storage access to copy a downloaded song into Ringtones; 10 and later do not. */
    fun needsStorage(context: Context, track: AudioTrack): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !track.uri.startsWith("content://media/") &&
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * Makes [track] the default ringtone. Blocking (copies a file): call off the main thread.
     * Throws when there is no file, the permission is missing or the system refuses.
     */
    fun set(context: Context, track: AudioTrack): Uri {
        val source = sourceOf(context, track) ?: throw IllegalStateException("not on the phone")
        check(canWrite(context)) { "no permission" }
        val ring = if (source.scheme == "file") publish(context, File(requireNotNull(source.path)), track) else source
        RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, ring)
        return ring
    }

    /** Copies a downloaded song into Ringtones/Yumeiro (MediaStore), or finds the copy made before. */
    private fun publish(context: Context, file: File, track: AudioTrack): Uri {
        require(file.exists()) { "file missing" }
        val resolver = context.contentResolver
        val name = "yumeiro_" + track.id.removePrefix("yt:").replace(UNSAFE_NAME, "_") + "." + (file.extension.ifBlank { "m4a" })
        val mime = when (file.extension.lowercase()) { "webm", "weba" -> "audio/webm"; "opus", "ogg" -> "audio/ogg"; "mp3" -> "audio/mpeg"; else -> "audio/mp4" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val path = Environment.DIRECTORY_RINGTONES + "/" + FOLDER + "/"
            resolver.query(collection, arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.RELATIVE_PATH}=?", arrayOf(name, path), null,
            )?.use { c -> if (c.moveToFirst()) return android.content.ContentUris.withAppendedId(collection, c.getLong(0)) }
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.TITLE, track.title)
                put(MediaStore.Audio.Media.ARTIST, track.artist)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, path)
                put(MediaStore.Audio.Media.IS_RINGTONE, 1)
                put(MediaStore.Audio.Media.IS_MUSIC, 0)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IllegalStateException("no MediaStore entry")
            try {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: throw IllegalStateException("no output")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return uri
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES), FOLDER).apply { mkdirs() }
        val out = File(dir, name)
        if (!out.exists() || out.length() != file.length()) file.copyTo(out, overwrite = true)
        @Suppress("DEPRECATION")
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        @Suppress("DEPRECATION")
        resolver.query(collection, arrayOf(MediaStore.Audio.Media._ID), "${MediaStore.Audio.Media.DATA}=?", arrayOf(out.absolutePath), null)
            ?.use { c -> if (c.moveToFirst()) return android.content.ContentUris.withAppendedId(collection, c.getLong(0)) }
        val values = ContentValues().apply {
            @Suppress("DEPRECATION") put(MediaStore.Audio.Media.DATA, out.absolutePath)
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.TITLE, track.title)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.IS_RINGTONE, true)
            put(MediaStore.Audio.Media.IS_MUSIC, false)
        }
        return resolver.insert(collection, values) ?: throw IllegalStateException("no MediaStore entry")
    }
}
