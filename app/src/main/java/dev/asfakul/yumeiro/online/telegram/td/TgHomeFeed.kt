/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

/**
 * r36 N4 (owner: "see TMPlayer, add the same feature to the Telegram home, look like our current home, the banners
 * are the Yumix playing-card carousel"). What the signed-in Telegram home shows, built from one read of each
 * starred chat's newest videos (the banner and the rows ask Telegram for nothing more):
 *
 * - [featured]: the banner's cards. The newest different titles across the starred chats: one card per show or film
 *   however many copies or episodes came, only real videos (no audio, no small clips), and only ones with a picture.
 *   None: no banner.
 * - [chatRows]: one row per starred chat, in the starred order, with its newest videos; "See all" only when the
 *   chat has more than the row shows. A chat with no videos gets no row.
 */
object TgHomeFeed {
    /** Cards in the banner at most. */
    const val FEATURED_MAX = 8
    /** Videos in a chat's row at most. */
    const val ROW_LIMIT = 12
    /** Videos read per starred chat: one more than a row shows, so the row knows whether to offer See all. */
    const val READ_PER_CHAT = ROW_LIMIT + 1
    /** Smaller files are clips, stickers and samples, not a featured title. */
    const val MIN_BYTES = 50L * 1024 * 1024

    data class ChatRow(val chatId: Long, val videos: List<TgVideo>, val more: Boolean)

    private val QUALITY = Regex("""(?i)\b(2160p|1080p|720p|480p|360p|4k|uhd|hdr|x26[45]|h\.?26[45]|hevc|web-?dl|webrip|bluray|brrip|hdrip|dual audio|esub|aac|10bit)\b""")
    private val BRACKETS = Regex("""[\[(][^\])]*[\])]""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val EPISODE = Regex("""(?i)\b(s\d{1,2}\s*[ ._-]?\s*e\d{1,4}|\d{1,2}x\d{1,3}|season\s*\d+|episode\s*\d+|ep\s*[._-]?\s*\d+|e\d{1,4})\b.*$""")

    /** Pure: the title a video stands for, so copies (720p / 1080p) and the episodes of one show share it. */
    fun titleKey(v: TgVideo): String {
        val raw = v.name.substringBeforeLast('.', v.name).ifBlank { v.caption.lineSequence().firstOrNull().orEmpty() }
        val t = raw.replace('_', ' ').replace('.', ' ')
            .replace(BRACKETS, " ").replace(EPISODE, " ").replace(QUALITY, " ")
            .lowercase().replace(NON_WORD, " ").trim()
        return t.ifBlank { "${v.chatId}_${v.messageId}" }
    }

    /** Pure: the banner's videos, newest first, one per title, at most [max]. */
    fun featured(pages: List<List<TgVideo>>, max: Int = FEATURED_MAX, minBytes: Long = MIN_BYTES): List<TgVideo> =
        pages.flatten()
            .filter { !it.audio && it.thumbFileId != 0 && it.size >= minBytes }
            .distinctBy { it.chatId to it.messageId }
            .sortedByDescending { it.date }
            .distinctBy { titleKey(it) }
            .take(max)

    /** r37 item 19: playing cards at the top of the Telegram home. */
    const val TOP_CARDS = 3
    /** r37 item 19: channel rows / chat cards on the home at most. */
    const val CHATS_MAX = 12

    /** r37 item 19: a channel or group that has videos (second card row). */
    data class ChatCard(val chatId: Long, val title: String, val photoFileId: Int, val newest: TgVideo)

    /**
     * Pure: the channels and groups (no private chats) with videos in [videos], starred ones first (in [starred]
     * order), then by their newest video. Chats not in [chats] are skipped (left / unknown).
     */
    fun chatCards(videos: List<TgVideo>, chats: List<TgChat>, starred: List<Long> = emptyList(), max: Int = CHATS_MAX): List<ChatCard> {
        val known = chats.filter { it.kind != TgChat.Kind.PRIVATE }.associateBy { it.id }
        val newest = videos.filter { !it.audio && it.chatId in known }.groupBy { it.chatId }.mapValues { (_, v) -> v.maxByOrNull { it.date }!! }
        val star = starred.distinct().reversed().withIndex().associate { (i, id) -> id to i }
        return newest.values.sortedWith(compareBy<TgVideo> { star[it.chatId] ?: Int.MAX_VALUE }.thenByDescending { it.date })
            .take(max).map { v -> known.getValue(v.chatId).let { c -> ChatCard(c.id, c.title, c.photoFileId, v) } }
    }

    /** Pure (r37 item 19): the three top cards: featured titles first, then any other video with a picture. */
    fun topCards(videos: List<TgVideo>, max: Int = TOP_CARDS): List<TgVideo> {
        val big = featured(listOf(videos), max)
        if (big.size >= max) return big
        val more = featured(listOf(videos), max * 4, minBytes = 0).filter { v -> big.none { it.chatId == v.chatId && it.messageId == v.messageId } }
        return (big + more).distinctBy { titleKey(it) }.take(max)
    }

    /** Pure (r44 N10, owner: "the Telegram home shows only the user's starred list"): [videos] from starred chats. */
    fun fromStarred(videos: List<TgVideo>, starred: Collection<Long>): List<TgVideo> {
        val ids = starred.toSet()
        return videos.filter { it.chatId in ids }
    }

    /** Pure: one row per starred chat that has videos, in [starred] order. */
    fun chatRows(starred: List<Long>, pages: Map<Long, List<TgVideo>>, limit: Int = ROW_LIMIT): List<ChatRow> =
        starred.distinct().mapNotNull { id ->
            val vids = pages[id].orEmpty().filter { !it.audio }.sortedByDescending { it.date }.distinctBy { it.messageId }
            if (vids.isEmpty()) null else ChatRow(id, vids.take(limit), vids.size > limit)
        }

    /** r41 item 52: cards in the Home spotlight at most. */
    const val SPOTLIGHT_MAX = 7

    /**
     * Pure (r41 item 52): the Home spotlight: videos from every channel and group in [chatIds], taken in turns (each
     * chat's best video first: a full-size file, then its newest), chats ordered by their newest video, one card per
     * title, only videos with a picture, at most [max].
     */
    fun spotlight(videos: List<TgVideo>, chatIds: Collection<Long>, max: Int = SPOTLIGHT_MAX): List<TgVideo> {
        val ids = chatIds.toSet()
        val byChat = videos.filter { !it.audio && it.thumbFileId != 0 && it.chatId in ids }
            .distinctBy { it.chatId to it.messageId }
            .groupBy { it.chatId }
            .mapValues { (_, v) -> v.sortedWith(compareByDescending<TgVideo> { it.size >= MIN_BYTES }.thenByDescending { it.date }) }
        val order = byChat.entries.sortedByDescending { e -> e.value.maxOf { it.date } }.map { it.value.toMutableList() }
        val out = ArrayList<TgVideo>(max); val seen = HashSet<String>()
        while (out.size < max && order.any { it.isNotEmpty() }) {
            for (q in order) {
                if (out.size >= max) break
                while (q.isNotEmpty()) { val v = q.removeAt(0); if (seen.add(titleKey(v))) { out += v; break } }
            }
        }
        return out
    }
}
