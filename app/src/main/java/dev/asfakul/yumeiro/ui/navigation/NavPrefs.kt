/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.outlined.Link
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings → Navigation bar.
 *
 * r31 §4 (owner): five fixed links, always on the bar in this order: Yumix, Music, Reading,
 * Library, Settings. Yumix, Music and Library are the pager tabs; Reading and Settings are pages
 * opened like pinned links. The person can add custom links after them (the bar scrolls
 * sideways when they do not fit) and reorder those; the fixed five never move or hide.
 */
object NavPrefs {
    const val SHORTCUT_PREFIX = "shortcut:"
    /** r31 §4: up to six custom links after the fixed five (the bar scrolls sideways). */
    const val MAX_SHORTCUTS = 6
    /** The fixed five, in bar order. */
    val FIXED: List<String> = listOf(
        Screen.Videos.route, Screen.Music.route, SHORTCUT_PREFIX + "reading", Screen.Library.route, SHORTCUT_PREFIX + "settings",
    )
    const val MIN_ITEMS = 5
    const val MAX_ITEMS = MIN_ITEMS + MAX_SHORTCUTS

    /** A shortcut the user can pin to the bar; tapping it opens that page. */
    enum class Shortcut(val id: String, val label: String, val detail: String, val item: BottomNavItem, val newer: Boolean = false) {
        MANGA("manga", tr(R.string.manga, "Manga"), tr(R.string.your_reading_list_and_manga_sources, "Your reading list and manga sources"), nav("manga", tr(R.string.manga, "Manga"), Icons.AutoMirrored.Filled.MenuBook, Icons.AutoMirrored.Outlined.MenuBook)),
        NOVELS("novels", tr(R.string.novels, "Novels"), tr(R.string.web_novels_from_lnreader_sources, "Web novels from LNReader sources"), nav("novels", tr(R.string.novels, "Novels"), Icons.Filled.AutoStories, Icons.Outlined.AutoStories)),
        LIVE("live", tr(R.string.live_tv, "Live TV"), tr(R.string.channels_and_your_playlists, "Channels and your playlists"), nav("live", tr(R.string.sports_live, "Live"), Icons.Filled.LiveTv, Icons.Outlined.LiveTv)),
        DOWNLOADS("downloads", tr(R.string.downloads, "Downloads"), tr(R.string.everything_saved_for_offline, "Everything saved for offline"), nav("downloads", tr(R.string.saved, "Saved"), Icons.Filled.Download, Icons.Outlined.Download)),
        EXTENSIONS("extensions", tr(R.string.extensions, "Extensions"), tr(R.string.install_and_manage_extensions, "Install and manage extensions"), nav("extensions", tr(R.string.exts, "Exts"), Icons.Filled.Extension, Icons.Outlined.Extension)),
        SOURCES("sources", tr(R.string.as_sources, "Sources"), tr(R.string.repositories_health_and_sites, "Repositories, health and sites"), nav("sources", tr(R.string.as_sources, "Sources"), Icons.Filled.Hub, Icons.Outlined.Hub)),
        YOUTUBE("youtube", tr(R.string.youtube, "YouTube"), tr(R.string.videos_from_youtube, "Videos from YouTube"), nav("youtube", tr(R.string.youtube, "YouTube"), Icons.Filled.SmartDisplay, Icons.Outlined.SmartDisplay)),
        SEARCH("search", tr(R.string.search, "Search"), tr(R.string.search_every_extension_at_once, "Search every extension at once"), nav("search", tr(R.string.search, "Search"), Icons.Filled.Search, Icons.Outlined.Search)),
        WEBSITES("websites", tr(R.string.websites, "Websites"), tr(R.string.play_videos_from_sites_you_saved, "Play videos from sites you saved"), nav("websites", tr(R.string.sites, "Sites"), Icons.Filled.Language, Icons.Outlined.Language)),
        TELEGRAM("telegram", tr(R.string.telegram, "Telegram"), tr(R.string.videos_from_public_telegram_channels, "Videos from public Telegram channels"), nav("telegram", tr(R.string.telegram, "Telegram"), Icons.AutoMirrored.Filled.Send, Icons.AutoMirrored.Outlined.Send)),
        // R28 item 23: public subreddit feeds (clips play with their sound).
        REDDIT("reddit", tr(R.string.reddit, "Reddit"), tr(R.string.public_subreddit_feeds, "Public subreddit feeds"), nav("reddit", tr(R.string.reddit, "Reddit"), Icons.Filled.Forum, Icons.Outlined.Forum)),
        // B15: live scores and fixtures (Live TV → Tools → Sports), pinnable like the other tools.
        SPORTS("sports", tr(R.string.sports_title, "Sports"), tr(R.string.sports_shortcut_detail, "Live scores and fixtures"), nav("sports", tr(R.string.sports_title, "Sports"), Icons.Filled.SportsSoccer, Icons.Outlined.SportsSoccer)),
        YUMIX("yumix", tr(R.string.yumix, "Yumix"), tr(R.string.anime_movies_and_shows_from_your, "Anime, movies and shows from your extensions"), nav("yumix", tr(R.string.yumix, "Yumix"), dev.asfakul.yumeiro.ui.components.YumixLogo.Filled, dev.asfakul.yumeiro.ui.components.YumixLogo.Icon)),
        YTMUSIC("ytmusic", tr(R.string.youtube_music, "YouTube Music"), tr(R.string.songs_albums_and_artists_online, "Songs, albums and artists online"), nav("ytmusic", tr(R.string.yt_music, "YT Music"), Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)),
        MIX("mix", tr(R.string.music_mix, "Music mix"), tr(R.string.your_songs_and_youtube_music_woven, "Your songs and YouTube Music woven together"), nav("mix", tr(R.string.mix, "Mix"), Icons.Filled.Shuffle, Icons.Outlined.Shuffle)),
        DEVICE_VIDEOS("device_videos", tr(R.string.device_videos, "Device videos"), tr(R.string.videos_and_folders_on_this_phone, "Videos and folders on this phone"), nav("device_videos", tr(R.string.device, "Device"), Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary)),
        MY_LIST("mylist", tr(R.string.my_list, "My List"), tr(R.string.titles_you_saved_in_yumix, "Titles you saved in Yumix"), nav("mylist", tr(R.string.my_list, "My List"), Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks)),
        HISTORY("history", tr(R.string.history, "History"), tr(R.string.continue_what_you_were_watching, "Continue what you were watching"), nav("history", tr(R.string.history, "History"), Icons.Filled.History, Icons.Outlined.History)),
        MARKET("market", tr(R.string.extension_market, "Extension market"), tr(R.string.find_and_install_new_extensions, "Find and install new extensions"), nav("market", tr(R.string.market, "Market"), Icons.Filled.Storefront, Icons.Outlined.Storefront)),
        HEALTH("health", tr(R.string.source_health, "Source health"), tr(R.string.which_sources_work_right_now, "Which sources work right now"), nav("health", tr(R.string.health, "Health"), Icons.Filled.MonitorHeart, Icons.Outlined.MonitorHeart)),
        EQUALIZER("equalizer", tr(R.string.equalizer, "Equalizer"), tr(R.string.sound_presets_and_bands, "Sound presets and bands"), nav("equalizer", "EQ", Icons.Filled.Equalizer, Icons.Outlined.Equalizer)),
        WATCH_TOGETHER("watch_together", tr(R.string.watch_together, "Watch together"), tr(R.string.watch_in_sync_with_friends, "Watch in sync with friends"), nav("watch_together", tr(R.string.together, "Together"), Icons.Filled.Groups, Icons.Outlined.Groups)),
        INBOX("inbox", tr(R.string.inbox, "Inbox"), tr(R.string.news_and_messages_from_yumeiro, "News and messages from Yumeiro"), nav("inbox", tr(R.string.inbox, "Inbox"), Icons.Filled.Inbox, Icons.Outlined.Inbox)),
        SETTINGS("settings", tr(R.string.settings, "Settings"), tr(R.string.every_option_in_one_place, "Every option in one place"), nav("settings", tr(R.string.settings, "Settings"), dev.asfakul.yumeiro.ui.icons.HugeIcons.Settings01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.Settings01)),
        // OL-10 (owner): the newer pages can be pinned too (shown only with NAV_MORE_DESTINATIONS).
        PROFILES("profiles", tr(R.string.profiles, "Profiles"), tr(R.string.whos_watching_pin_18_per_person, "Who's watching, PIN, 18+ per person"), nav("profiles", tr(R.string.profiles, "Profiles"), Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle), newer = true),
        STATS("stats", tr(R.string.your_statistics, "Your statistics"), tr(R.string.streaks_totals_and_the_activity_map, "Streaks, totals and the activity map"), nav("stats", tr(R.string.stats, "Stats"), Icons.Filled.Insights, Icons.Outlined.Insights), newer = true),
        UPCOMING("upcoming", tr(R.string.airing_soon, "Airing soon"), tr(R.string.new_episodes_of_what_you_follow, "New episodes of what you follow"), nav("upcoming", tr(R.string.bs9_s_airing, "Airing"), Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth), newer = true),
        READING("reading", tr(R.string.reading, "Reading"), tr(R.string.manga_and_books_you_read, "Manga and books you read"), nav("reading", tr(R.string.reading, "Reading"), dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen01Duo, dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen01)),
        // B21: the assistant space, pinnable to the bar (phone) or the rail (TV).
        ASSISTANT("assistant", tr(R.string.yumeiro_ai, "Yumeiro AI"), tr(R.string.ask_for_what_to_watch_or, "Ask for what to watch or read next"), nav("assistant", "AI", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome)),
        TRACKING("tracking", tr(R.string.tracking, "Tracking"), tr(R.string.anilist_and_myanimelist_sync, "AniList and MyAnimeList sync"), nav("tracking", tr(R.string.tracking, "Tracking"), Icons.Filled.TrackChanges, Icons.Outlined.TrackChanges), newer = true),
        // H-12 (owner item 12): straight to "Play link" (URL, M3U8, MPD, RTSP, magnet), the Network Stream page.
        NETWORK_STREAM("network_stream", tr(R.string.network_stream, "Network stream"), tr(R.string.play_a_link_url_m3u8_dash, "Play a link: URL, M3U8, DASH, RTSP or magnet"), nav("network_stream", tr(R.string.stream, "Stream"), Icons.Filled.Link, Icons.Outlined.Link)),
        ;
        companion object {
            fun of(id: String?): Shortcut? = entries.firstOrNull { it.id == id }
            /** OL-10: what Settings -> Navigation bar offers (the newer ones only with their flags on). */
            fun offered(): List<Shortcut> = entries.filter { s ->
                isCustom(s) && (!s.newer || (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.NAV_MORE_DESTINATIONS) &&
                    (s != STATS || dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PROFILE_STATS))))
            }
        }
    }

    data class Config(
        /** The pager tabs (always all three). Kept for callers that read it. */
        val tabs: List<String> = DEFAULT_TABS,
        /** Custom links the person added (never one of the fixed five). */
        val shortcuts: List<Shortcut> = emptyList(),
        /** Order of the custom links. Empty = the order they were added. */
        val order: List<String> = emptyList(),
    ) {
        val size get() = FIXED.size + shortcuts.size
        /** Bar routes in bar order: the fixed five, then the custom links. */
        val routes: List<String> get() {
            val custom = shortcuts.map { SHORTCUT_PREFIX + it.id }
            return FIXED + (order.filter { it in custom } + custom).distinct()
        }
    }

    private val DEFAULT_TABS = bottomNavItems.map { it.route }
    /** Shortcuts that duplicate a fixed link or the Yumix slot itself: never a custom link. */
    private val NOT_CUSTOM = setOf("reading", "settings", "yumix")
    private const val PREFS = "yu_nav"
    private val _config = MutableStateFlow(Config())
    val config: StateFlow<Config> = _config.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _config.value = sanitize(
            Config(
                shortcuts = p.getString("shortcuts", null)?.split(',')?.mapNotNull { Shortcut.of(it) }.orEmpty(),
                order = p.getString("order", null)?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
            ),
        )
        loaded = true
    }

    /** True for a link the person can add, move and remove (not one of the fixed five). */
    fun isCustom(s: Shortcut): Boolean = s.id !in NOT_CUSTOM

    /** All three tabs, no fixed duplicates, no repeats, at most [MAX_SHORTCUTS] custom links. */
    internal fun sanitize(c: Config): Config {
        val shortcuts = c.shortcuts.filter { isCustom(it) }.distinct().take(MAX_SHORTCUTS)
        val custom = shortcuts.map { SHORTCUT_PREFIX + it.id }
        val order = (c.order.filter { it in custom } + custom).distinct()
        return Config(DEFAULT_TABS, order.mapNotNull { Shortcut.of(it.removePrefix(SHORTCUT_PREFIX)) }, order)
    }

    /**
     * Moves custom link [route] to bar position [to]. The fixed five keep positions 0–4, so a
     * custom link moves only within positions 5 until size. False otherwise.
     */
    fun move(context: Context, route: String, to: Int): Boolean {
        val c = _config.value
        val r = c.routes.toMutableList()
        val from = r.indexOf(route)
        if (from < FIXED.size || to !in FIXED.size until r.size) return false
        if (from == to) return true
        r.add(to, r.removeAt(from))
        return commit(context, c.copy(order = r.drop(FIXED.size)))
    }

    /** The fixed tabs cannot be hidden (r31 §4): always false. */
    @Suppress("UNUSED_PARAMETER")
    fun setTab(context: Context, route: String, shown: Boolean): Boolean = false

    fun setShortcut(context: Context, shortcut: Shortcut, shown: Boolean): Boolean {
        if (!isCustom(shortcut)) return false
        val c = _config.value
        if (shown && shortcut in c.shortcuts) return true
        val next = if (shown) c.copy(shortcuts = c.shortcuts + shortcut, order = c.order + (SHORTCUT_PREFIX + shortcut.id))
            else c.copy(shortcuts = c.shortcuts - shortcut, order = c.order - (SHORTCUT_PREFIX + shortcut.id))
        return commit(context, next)
    }

    fun reset(context: Context) { commit(context, Config()) }

    /** False when the change would pass the custom-link limit (the caller explains why). */
    private fun commit(context: Context, next: Config): Boolean {
        if (next.shortcuts.size > MAX_SHORTCUTS) return false
        val clean = sanitize(next)
        _config.value = clean
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("shortcuts", clean.shortcuts.joinToString(",") { it.id })
            .putString("order", clean.order.joinToString(","))
            .remove("tabs")
            .apply()
        return true
    }

    /** The pager tabs, in order: Yumix, Music, Library. */
    @Suppress("UNUSED_PARAMETER")
    fun tabItems(c: Config): List<BottomNavItem> = bottomNavItems

    /** Everything on the bar: the fixed five, then the custom links. */
    fun barItems(c: Config): List<BottomNavItem> = c.routes.mapNotNull { r ->
        bottomNavItems.firstOrNull { it.route == r } ?: Shortcut.of(r.removePrefix(SHORTCUT_PREFIX))?.item
    }

    private fun nav(id: String, label: String, sel: androidx.compose.ui.graphics.vector.ImageVector, unsel: androidx.compose.ui.graphics.vector.ImageVector) =
        BottomNavItem(SHORTCUT_PREFIX + id, label, sel, unsel, if (id == "reading" || id == "settings") "nav_tab_$id" else "nav_shortcut_$id")
}
