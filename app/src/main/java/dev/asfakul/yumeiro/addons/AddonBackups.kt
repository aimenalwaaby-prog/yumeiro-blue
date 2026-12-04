/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.addons

import android.content.Context
import org.json.JSONObject
import java.io.File

// Precompiled once (RegexGuardTest).
private val RX_ADDON_SAFE = Regex("[^A-Za-z0-9._-]")

/**
 * R28 item 44: the copy of an add-on kept from before its last update, so it can be rolled back.
 *
 * One earlier version is kept per add-on (most repositories only list the newest build, so the copy
 * on the phone is the only way back). Each lives in `files/addon-prev/<category>/<key>/`: `payload`
 * (the file or folder as it was) and `meta.json` (its version, when it was saved, and whatever the
 * owning manager needs to put it back). Rolling back swaps the two, so a rollback can be undone.
 */
object AddonBackups {
    data class Saved(val version: String, val savedAt: Long, val meta: String)

    fun safe(key: String): String = key.replace(RX_ADDON_SAFE, "_").take(120)

    private fun root(context: Context) = File(context.filesDir, "addon-prev")
    fun dir(context: Context, category: String, key: String) = File(root(context), "${safe(category)}/${safe(key)}")
    fun payload(context: Context, category: String, key: String) = File(dir(context, category, key), "payload")

    /** Keeps a copy of [from] (a file or a folder) as the previous version. Replaces an older kept copy. */
    @Synchronized
    fun save(context: Context, category: String, key: String, version: String, meta: String, from: File) {
        if (!from.exists()) return
        val d = dir(context, category, key)
        val staging = File(d.parentFile, d.name + ".new")
        staging.deleteRecursively(); staging.mkdirs()
        val out = File(staging, "payload")
        if (from.isDirectory) from.copyRecursively(out, overwrite = true) else from.copyTo(out, overwrite = true)
        out.setWritable(true)
        File(staging, "meta.json").writeText(JSONObject().put("v", version).put("at", System.currentTimeMillis()).put("m", meta).toString())
        d.deleteRecursively()
        if (!staging.renameTo(d)) { staging.deleteRecursively(); error("Couldn't keep the previous version") }
    }

    fun read(context: Context, category: String, key: String): Saved? = runCatching {
        val d = dir(context, category, key)
        if (!File(d, "payload").exists()) return null
        val o = JSONObject(File(d, "meta.json").readText())
        Saved(o.optString("v"), o.optLong("at"), o.optString("m"))
    }.getOrNull()

    fun drop(context: Context, category: String, key: String) { dir(context, category, key).deleteRecursively() }

    /** Bytes kept for rollbacks, all add-ons. */
    fun totalBytes(context: Context): Long = root(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Removes every kept copy (Settings → Add-ons & libraries → Free the rollback space). */
    fun clearAll(context: Context) { root(context).deleteRecursively() }
}
