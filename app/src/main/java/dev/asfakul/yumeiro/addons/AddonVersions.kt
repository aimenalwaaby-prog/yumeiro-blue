/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.addons

// Precompiled once (RegexGuardTest).
private val RX_VERSION_PARTS = Regex("[^0-9A-Za-z]+")
private val RX_VERSION_DIGITS = Regex("^(\\d+)(.*)$")

/**
 * R28 item 43: compares the version strings script repositories publish ("1.2.10", "v2.0",
 * "0.4.1-beta", "12"). Numbers compare as numbers (1.10 > 1.9), a release beats its own pre-release
 * (1.0 > 1.0-beta), and a missing part counts as 0 (1.0 == 1). Pure; unit-tested.
 */
object AddonVersions {
    fun compare(a: String, b: String): Int {
        val x = parts(a); val y = parts(b)
        val n = maxOf(x.size, y.size)
        for (i in 0 until n) {
            val p = x.getOrNull(i); val q = y.getOrNull(i)
            val pn = p?.first; val ps = p?.second.orEmpty()
            val qn = q?.first; val qs = q?.second.orEmpty()
            val c = when {
                p == null && q == null -> 0
                p == null -> if (qn != null) (if (qn == 0L && qs.isEmpty()) 0 else -1) else 1
                q == null -> if (pn != null) (if (pn == 0L && ps.isEmpty()) 0 else 1) else -1
                pn != null && qn != null -> pn.compareTo(qn).takeIf { it != 0 } ?: suffix(ps, qs)
                pn != null -> 1
                qn != null -> -1
                else -> ps.compareTo(qs, ignoreCase = true)
            }
            if (c != 0) return c.coerceIn(-1, 1)
        }
        return 0
    }

    /** True when [offered] is a newer version than [installed]. A blank side never counts as newer. */
    fun newer(offered: String, installed: String): Boolean =
        offered.isNotBlank() && offered.trim() != installed.trim() && compare(offered, installed) > 0

    /** Each part: its leading number (null for words like "beta") and what follows the number. */
    private fun parts(v: String): List<Pair<Long?, String>> =
        v.trim().removePrefix("v").removePrefix("V").split(RX_VERSION_PARTS).filter { it.isNotEmpty() }.map { part ->
            val m = RX_VERSION_DIGITS.find(part)
            if (m != null) (m.groupValues[1].take(18).toLongOrNull() ?: Long.MAX_VALUE) to m.groupValues[2] else null to part
        }

    /** "" (plain number) beats a suffix such as "rc1" on the same number. */
    private fun suffix(a: String, b: String): Int = when {
        a == b -> 0
        a.isEmpty() -> 1
        b.isEmpty() -> -1
        else -> a.compareTo(b, ignoreCase = true)
    }
}
