/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.reading

/**
 * r39 item 31: which chapters a "Download" choice means, for manga and novels alike. Pure (unit tested).
 *
 * Chapters come in reading order (first chapter first). "Next N" starts after the furthest chapter the person has
 * read (or the one they are reading), so it never re-downloads what they already finished; "Unread" and "All" skip
 * what is already on the phone. Nothing here touches the disk or the network.
 */
object ReadingDownloads {
    enum class Choice(val count: Int) { NEXT_1(1), NEXT_5(5), NEXT_10(10), NEXT_25(25), UNREAD(Int.MAX_VALUE), ALL(Int.MAX_VALUE) }

    /**
     * @param order chapter keys in reading order (first first)
     * @param read keys marked read
     * @param saved keys already on the phone
     * @param current the chapter being read (resume point), if any
     */
    fun pick(order: List<String>, read: Set<String>, saved: Set<String>, current: String?, choice: Choice): List<String> {
        if (order.isEmpty()) return emptyList()
        return when (choice) {
            Choice.ALL -> order.filter { it !in saved }
            Choice.UNREAD -> order.filter { it !in read && it !in saved }
            else -> {
                val lastRead = order.indexOfLast { it in read }
                val cur = current?.let { order.indexOf(it) } ?: -1
                // Reading chapter X (not finished): X is next. Finished X: X+1 is next.
                val start = when {
                    cur >= 0 && order[cur] !in read -> maxOf(cur, lastRead + 1)
                    else -> maxOf(cur, lastRead) + 1
                }.coerceIn(0, order.size)
                order.drop(start).filter { it !in saved && it !in read }.take(choice.count)
            }
        }
    }

    /** "12 MB" style size for a row, decimal units like the rest of Downloads. */
    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1e9)
        bytes >= 1_000_000L -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1e6)
        bytes >= 1_000L -> "${bytes / 1_000L} KB"
        else -> "$bytes B"
    }
}
