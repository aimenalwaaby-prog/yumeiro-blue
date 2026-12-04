/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import java.text.Normalizer
import java.util.Locale

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_YTDISCOVERY_HOT_1 = Regex("\\p{M}+")
private val RX_YTDISCOVERY_HOT_2 = Regex("[^\\p{L}\\p{N}]+")

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_YTDISCOVERY_1 = Regex("\\s+")

/**
 * Where one YouTube / YouTube Music shelf gets its items. Unlike the old fixed [YtShelf] list, feeds
 * are planned per person from what they play, search and pin ([YtDiscovery.plan]).
 */
data class YtFeed(
    val kind: Kind,
    /** Kiosk id, search text or video id (for [Kind.RELATED]). */
    val arg: String,
    val title: String,
    /** Small label above the title ("Because you played", "Your topic", "Trending"...). */
    val overline: String,
    val music: Boolean,
) {
    /** R28-33: [RISING] = a search narrowed to smaller channels the profile hasn't watched yet ([YtDiscovery.rising]). */
    enum class Kind { KIOSK, QUERY, RELATED, RISING }
    /** Stable id for caches, keys and saved chip selection. */
    val id: String get() = "${kind.name.lowercase()}:${if (music) "m" else "v"}:${YtDiscovery.fold(arg)}"
    /** Only searches page forever; kiosks and related lists are one page. */
    val pages: Boolean get() = kind == Kind.QUERY
}

/**
 * Plans the YouTube / YouTube Music home. Pure → unit tested (YtDiscoveryTest).
 *
 * Order: personal shelves first (related to recent plays, favourite channels), then the user's
 * own topics, recent searches, a live trending chart, and a small "explore" mix that rotates every
 * day (and on "Shuffle") so the page is never the same fixed list. Everything is de-duplicated.
 */
object YtDiscovery {
    /** Large, varied pools; only a few are shown each day. */
    internal val VIDEO_POOL = listOf(
        "anime openings", "amv edit", "anime news this week", "studio ghibli", "vtuber highlights", "game trailers",
        "speedrun", "film essays", "cooking japan street food", "tokyo walk 4k", "science explained", "retro gaming",
        "movie trailers", "stand up comedy", "music live session", "japanese city pop live", "manga drawing timelapse", "tech reviews",
    )
    internal val MUSIC_POOL = listOf(
        "anime songs", "j-pop hits", "city pop", "lofi hip hop", "vocaloid", "k-pop", "jazz cafe", "synthwave",
        "acoustic covers", "anime ost piano", "rock anthems", "edm festival", "r&b slow jams", "classical focus",
        "workout music", "indie pop", "game soundtrack", "rain ambience",
    )
    val DEFAULT_VIDEO_TOPICS = listOf("Anime openings", "AMV")
    val DEFAULT_MUSIC_TOPICS = listOf("J-Pop", "Lo-fi")

    data class Input(
        val music: Boolean,
        /** Most recent first. */
        val history: List<YtItem>,
        val topics: List<String>,
        /** Most recent first. */
        val searches: List<String>,
        /** Changes once a day (e.g. epoch day) plus the user's shuffle count. */
        val rotation: Long,
        val maxFeeds: Int = 12,
    )

    fun plan(input: Input): List<YtFeed> {
        val m = input.music
        val out = LinkedHashMap<String, YtFeed>()
        fun add(f: YtFeed) { if (f.arg.isNotBlank() && out.size < input.maxFeeds) out.putIfAbsent(dedupeKey(f), f) }

        val mine = input.history.filter { it.music == m }
        // 1. "Because you played": related lists for the two most recent distinct plays.
        mine.distinctBy { it.id }.take(2).forEach {
            add(YtFeed(YtFeed.Kind.RELATED, it.id, it.title.take(60), if (m) tr(R.string.because_you_listened_to, "Because you listened to") else tr(R.string.because_you_watched, "Because you watched"), m))
        }
        // 2. Channels / artists you come back to (at least twice).
        mine.mapNotNull { it.channel.removeSuffix(" - Topic").trim().takeIf { c -> c.isNotEmpty() } }
            .groupingBy { it }.eachCount().filter { it.value >= 2 }
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(2).forEach { (channel, _) ->
                add(YtFeed(YtFeed.Kind.QUERY, if (m) "$channel songs" else channel, channel, if (m) tr(R.string.artist_you_play, "Artist you play") else tr(R.string.channel_you_watch, "Channel you watch"), m))
            }
        // 2b. R28-33: smaller creators on the profile's own interests (its first topic, else its newest search, else
        // today's explore pick), so the page is not only the channels everyone already sees.
        (input.topics.firstOrNull() ?: input.searches.firstOrNull() ?: rotate(if (m) MUSIC_POOL else VIDEO_POOL, input.rotation).firstOrNull())
            ?.let { add(YtFeed(YtFeed.Kind.RISING, it, it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }, if (m) tr(R.string.rising_artists, "Rising artists") else tr(R.string.smaller_channels, "Smaller channels"), m)) }
        // 3. Your topics, in your order.
        input.topics.forEach { add(YtFeed(YtFeed.Kind.QUERY, it, it, tr(R.string.your_topic, "Your topic"), m)) }
        // 4. Your newest searches (skipping ones that are already a topic).
        input.searches.take(4).forEach { if (out.size < input.maxFeeds) add(YtFeed(YtFeed.Kind.QUERY, it, it, tr(R.string.from_your_searches, "From your searches"), m)) }
        // 5. Live chart.
        if (m) add(YtFeed(YtFeed.Kind.KIOSK, "trending_music", "Trending music", "Trending", true))
        else {
            add(YtFeed(YtFeed.Kind.KIOSK, "trending_gaming", "Trending in gaming", "Trending", false))
            add(YtFeed(YtFeed.Kind.KIOSK, "live", "Live now", "Trending", false))
        }
        // 6. Explore mix: 3 picks from the pool, rotated daily / on shuffle.
        rotate(if (m) MUSIC_POOL else VIDEO_POOL, input.rotation).take(3).forEach {
            add(YtFeed(YtFeed.Kind.QUERY, it, it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }, "Explore", m))
        }
        return out.values.toList()
    }

    /** Deterministic shuffle: same rotation → same order (so the page doesn't jump while open). */
    internal fun <T> rotate(pool: List<T>, rotation: Long): List<T> {
        if (pool.isEmpty()) return pool
        val r = java.util.Random(rotation * -7046029254386353131L + 7)
        return pool.shuffled(r)
    }

    /** R28-33: views at or below this count as a smaller creator's video. */
    const val RISING_MAX_VIEWS = 150_000L

    /**
     * R28-33: smaller / underrated creators from search results. Keeps videos with a known view count up to [maxViews]
     * (no live streams), from channels not in [known] (the profile's own history), one per channel so a single
     * channel can't fill the row. Pure.
     */
    fun rising(items: List<YtItem>, known: Collection<String>, maxViews: Long = RISING_MAX_VIEWS, max: Int = 24): List<YtItem> {
        val seen = known.map { fold(it.removeSuffix(" - Topic")) }.toMutableSet()
        return items.filter { !it.live && it.views in 0..maxViews && it.channel.isNotBlank() }
            .filter { seen.add(fold(it.channel.removeSuffix(" - Topic"))) }
            .take(max)
    }

    private fun dedupeKey(f: YtFeed) = when (f.kind) {
        YtFeed.Kind.QUERY -> "q:" + fold(f.arg.removeSuffix(" songs"))
        YtFeed.Kind.RISING -> "r:" + fold(f.arg)
        else -> f.id
    }

    /** Lower-case, accents removed, punctuation collapsed: "J-Pop" == "jpop" == "J Pop". */
    fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(RX_YTDISCOVERY_HOT_1, "").lowercase(Locale.ROOT).replace(RX_YTDISCOVERY_HOT_2, "")

    /** Cleans a typed topic; null when empty or too long to be a topic. */
    fun cleanTopic(raw: String): String? = raw.trim().replace(RX_YTDISCOVERY_1, " ").takeIf { it.length in 2..60 }

    /** Adds [topic] to the front (moving it if it already exists), capped at [max]. */
    fun withTopic(topics: List<String>, topic: String, max: Int = 12): List<String> {
        val t = cleanTopic(topic) ?: return topics
        return (listOf(t) + topics.filterNot { fold(it) == fold(t) }).take(max)
    }

    fun withoutTopic(topics: List<String>, topic: String): List<String> = topics.filterNot { fold(it) == fold(topic) }

    /** "Related" ideas for the chip row after a search: YouTube's own autocomplete, minus duplicates. */
    fun relatedChips(query: String, suggestions: List<String>, existing: List<String>, max: Int = 6): List<String> {
        val seen = (existing + query).map(::fold).toMutableSet()
        return suggestions.mapNotNull { cleanTopic(it) }.filter { seen.add(fold(it)) }.take(max)
    }
}

/** The user's pinned YouTube / YouTube Music topics (device-only, like history; R28-33: each profile its own). */
object YtTopics {
    private const val PREFS = "yt_topics"
    private fun key(music: Boolean) = if (music) "music" else "video"
    private const val SHUFFLE = "shuffle"
    private fun prefs(c: Context) = c.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, PREFS), Context.MODE_PRIVATE)

    fun load(c: Context, music: Boolean): List<String> {
        val p = prefs(c)
        if (!p.contains(key(music))) return if (music) YtDiscovery.DEFAULT_MUSIC_TOPICS else YtDiscovery.DEFAULT_VIDEO_TOPICS
        return p.getString(key(music), "").orEmpty().split('\n').filter { it.isNotBlank() }
    }

    fun save(c: Context, music: Boolean, topics: List<String>) {
        prefs(c).edit().putString(key(music), topics.joinToString("\n")).apply()
    }

    fun shuffleCount(c: Context): Long = prefs(c).getLong(SHUFFLE, 0L)
    fun bumpShuffle(c: Context): Long {
        val p = prefs(c)
        val n = p.getLong(SHUFFLE, 0L) + 1
        p.edit().putLong(SHUFFLE, n).apply()
        return n
    }
}
