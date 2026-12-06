/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

/**
 * r37 item 30: a set of host names kept as 64-bit hashes in one open-addressing array. A host list like StevenBlack
 * (~85 000 names) takes about 1.5 MB this way instead of ~10 MB of strings, so low-RAM phones can keep several lists
 * on. A false match needs two different names with the same 64-bit hash (practically never).
 */
class HostSet private constructor(private var table: LongArray, private var count: Int) {
    constructor(expected: Int = 16) : this(LongArray(capacityFor(expected)), 0)

    val size: Int get() = count

    fun add(host: String): Boolean = addHash(hash(host))

    fun addHash(h: Long): Boolean {
        if ((count + 1) * 2 > table.size) grow()
        return put(table, h).also { if (it) count++ }
    }

    fun addAll(other: HostSet) { for (h in other.table) if (h != 0L) addHash(h) }

    operator fun contains(host: String): Boolean = containsHash(hash(host))

    fun containsHash(h: Long): Boolean {
        val mask = table.size - 1
        var i = (mix(h) and mask.toLong()).toInt()
        while (true) {
            val v = table[i]
            if (v == 0L) return false
            if (v == h) return true
            i = (i + 1) and mask
        }
    }

    /** The stored hashes (for the on-disk index). */
    fun hashes(): LongArray = table.filter { it != 0L }.toLongArray()

    private fun grow() {
        val next = LongArray(table.size * 2)
        for (h in table) if (h != 0L) put(next, h)
        table = next
    }

    companion object {
        private fun capacityFor(n: Int): Int {
            var c = 16
            while (c < n * 2 + 2) c = c shl 1
            return c
        }

        private fun put(t: LongArray, h: Long): Boolean {
            val mask = t.size - 1
            var i = (mix(h) and mask.toLong()).toInt()
            while (true) {
                val v = t[i]
                if (v == 0L) { t[i] = h; return true }
                if (v == h) return false
                i = (i + 1) and mask
            }
        }

        private fun mix(h: Long): Long {
            var x = h xor (h ushr 33)
            x *= -0xae502812aa7333L
            return x xor (x ushr 33)
        }

        /** FNV-1a over the lower-cased name; never 0 (0 marks an empty slot). */
        fun hash(host: String, from: Int = 0): Long {
            var h = -0x340d631b7bdddcdbL
            for (i in from until host.length) {
                var c = host[i]
                if (c in 'A'..'Z') c += 32
                h = (h xor c.code.toLong()) * 0x100000001b3L
            }
            return if (h == 0L) 1L else h
        }

        fun of(hashes: LongArray): HostSet = HostSet(hashes.size).also { s -> hashes.forEach { s.addHash(it) } }
    }
}
