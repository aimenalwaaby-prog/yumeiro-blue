/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import java.io.File

/** r36 A4: page bytes for the reader. (Fail-before seam: no disk copy yet, every call downloads.) */
class MangaPageBytes(private val dir: File, private val maxBytes: Long) {
    suspend fun get(key: String, fetch: suspend () -> ByteArray): ByteArray = fetch()
}
