/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.content.Context
import android.content.SharedPreferences

/**
 * r41 item 57: each profile has its own settings. Until now the theme, language, player, subtitle, picture,
 * reader and layout settings were one app-wide file, so changing them in one profile changed every profile.
 *
 * Every preference lookup goes through [MTApplication.getSharedPreferences] (the Activity hands its lookups to the
 * application, G12 X2-3), which calls [route]. For a name in [SETTINGS] and a profile other than the main one the
 * file becomes `<name>@p<id>` (the same naming as [Profiles.prefsName]); the main profile keeps the original files,
 * so nothing moves on update. The first time a profile opens one of these files it starts as a copy of the main
 * profile's values (a new profile looks like the app it was made in, then changes on its own). A profile switch
 * restarts the app, so nothing read for one profile stays in memory for another.
 *
 * Backup, restore and reset work on the real file names ([raw]); they must not be redirected.
 */
object ProfilePrefs {
    /** Personal settings files that are kept per profile. Device-wide ones (network, notifications, app lock, TV
     *  mode, updates, downloads folder) and extension settings stay shared. */
    val SETTINGS: Set<String> = setOf(
        "mt_appearance",          // theme, accent, UI scale, background
        "mt_language",            // app language
        "mt_player",              // player settings (skip, gestures, speed, autoplay)
        "mt_player_video_prefs",  // local video favourites and hidden folders
        "mt_player_eq_prefs",     // equalizer
        "mt_subtitle_style",      // subtitle look
        "yu_video_prefs",         // Anime4K / video enhancement
        "yu_picture",             // picture look (brightness, contrast...)
        "yu_audio_quality",
        "yumeiro_drc",
        "watch_prefs",            // audio / subtitle languages
        "yu_opening_kinds",
        "yu_last_played",
        "yumeiro_listening",
        "manga_reader", "manga_home", "novel_reader",
        "home_layout", "shelf_layout", "yu_sort", "yu_top_nav", "yumeiro_space",
        "yt_prefs", "reddit_prefs", "genre_memory", "yumix_episodes", "yu_anticipation",
    )

    /** Which profile-scoped settings files were already seeded from the main profile. "_" = never backed up. */
    private const val SEEDED = "_profile_prefs_seeded"

    private val bypass = ThreadLocal<Boolean>()

    /** The file name to open for [name] in the current profile. */
    fun route(context: Context, name: String?): String? {
        if (name == null || name !in SETTINGS || bypass.get() == true) return name
        val id = runCatching { Profiles.currentId(context) }.getOrDefault(Profiles.DEFAULT)
        return if (id == Profiles.DEFAULT) name else "$name@p$id"
    }

    /**
     * Opens [name] for the current profile; [base] is the un-routed lookup (the application's super call).
     * Seeds a profile's copy from the main profile's file once.
     */
    fun open(context: Context, name: String?, mode: Int, base: (String?, Int) -> SharedPreferences): SharedPreferences {
        val target = route(context, name)
        if (target == name || name == null) return base(name, mode)
        val mine = base(target, mode)
        val seeded = base(SEEDED, Context.MODE_PRIVATE)
        if (!seeded.getBoolean(target, false)) synchronized(this) {
            if (!seeded.getBoolean(target, false)) {
                val main = base(name, mode).all
                val e = mine.edit()
                main.forEach { (k, v) -> if (!mine.contains(k)) put(e, k, v) }
                e.commit()
                seeded.edit().putBoolean(target!!, true).commit()
            }
        }
        return mine
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(e: SharedPreferences.Editor, k: String, v: Any?) {
        when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v)
            is String -> e.putString(k, v)
            is Set<*> -> e.putStringSet(k, v as Set<String>)
        }
    }

    /** The file called exactly [name] (backup, restore, reset), never redirected to the current profile. */
    fun raw(context: Context, name: String, mode: Int = Context.MODE_PRIVATE): SharedPreferences {
        val was = bypass.get()
        bypass.set(true)
        try { return context.applicationContext.getSharedPreferences(name, mode) } finally { bypass.set(was) }
    }

    /** A removed profile's settings files and seed marks go with it. */
    fun removeProfile(context: Context, id: String) {
        val app = context.applicationContext
        val seeded = raw(app, SEEDED).edit()
        SETTINGS.forEach { n -> runCatching { app.deleteSharedPreferences("$n@p$id") }; seeded.remove("$n@p$id") }
        seeded.commit()
    }
}
