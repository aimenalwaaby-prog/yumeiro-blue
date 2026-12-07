/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

enum class ThemeMode(val label: String, val description: String, val yumekage: Boolean = false) {
    SYSTEM(tr(R.string.system, "System"), tr(R.string.tsuki_night_washi_day_follows_the, "Tsuki Night / Washi Day — follows the device light / dark setting")),
    LIGHT(tr(R.string.washi_day, "Washi Day"), tr(R.string.always_light_warm_paper_with_a, "Always light — warm paper with a deep amber accent")),
    DARK(tr(R.string.tsuki_night, "Tsuki Night"), tr(R.string.always_dark_sumi_ink_with_a, "Always dark — sumi ink with a moonlight-gold accent")),
    DYNAMIC(tr(R.string.material_you, "Material You"), tr(R.string.colors_from_your_wallpaper_android_12, "Colors from your wallpaper (Android 12+)")),
    TIME(tr(R.string.time_of_day, "Time of day"), tr(R.string.morning_noon_afternoon_evening_and_midnight, "Morning, noon, afternoon, evening and midnight moods")),
    AFTERGLOW(tr(R.string.afterglow, "Afterglow"), tr(R.string.warm_ember_accent_on_deep_black, "Warm ember accent on deep black")),
    // r37 item 1: the Yumekage set (dark). Names are proper names and stay as written in every language.
    YUMEKAGE("Yumekage", tr(R.string.yk_yumekage, "Dream shadow: lavender glow on violet ink"), yumekage = true),
    KUROTSUKI("Kurotsuki", tr(R.string.yk_kurotsuki, "Black moon: silver light on pure night"), yumekage = true),
    GETSUGA("Getsuga", tr(R.string.yk_getsuga, "Crescent fang: icy steel blue on black"), yumekage = true),
    YAMIGETSU("Yamigetsu", tr(R.string.yk_yamigetsu, "Dark moon: deep violet in the gloom"), yumekage = true),
    REIKAGE("Reikage", tr(R.string.yk_reikage, "Spirit shadow: ghostly mint on deep teal"), yumekage = true),
    YUMEJIN("Yumejin", tr(R.string.yk_yumejin, "Dreamer: soft rose on dusky plum"), yumekage = true),
    KUROGAMI("Kurogami", tr(R.string.yk_kurogami, "Black god: crimson on obsidian"), yumekage = true),
    SHINGETSU("Shingetsu", tr(R.string.yk_shingetsu, "New moon: pale blue on navy black"), yumekage = true),
    TENEBANE("Tenebane", tr(R.string.yk_tenebane, "Heavenly feather: pearl gold on slate"), yumekage = true),
    YUMETSURA("Yumetsura", tr(R.string.yk_yumetsura, "Dream mask: coral on dark lacquer"), yumekage = true),
    RAIGETSU("Raigetsu", tr(R.string.yk_raigetsu, "Thunder moon: electric yellow on storm slate"), yumekage = true),
    AKATSUKI("Akatsuki", tr(R.string.yk_akatsuki, "Dawn: red-orange first light on night"), yumekage = true),
    TSUKIYOMI("Tsukiyomi", tr(R.string.yk_tsukiyomi, "Moon god: silver lavender on indigo"), yumekage = true),
    YORUTSUKI("Yorutsuki", tr(R.string.yk_yorutsuki, "Night moon: warm amber on blue night"), yumekage = true),
    KUROYUME("Kuroyume", tr(R.string.yk_kuroyume, "Black dream: magenta on deep black"), yumekage = true),
    GETSUMEI("Getsumei", tr(R.string.yk_getsumei, "Moonlight: bright moon white on cool grey"), yumekage = true),
    YAMIKAGE("Yamikage", tr(R.string.yk_yamikage, "Dark shadow: lime glint on forest black"), yumekage = true),
    TSUKIKAGE("Tsukikage", tr(R.string.yk_tsukikage, "Moon shadow: soft blue-grey mist"), yumekage = true),
    YUMEAKUMA("Yumeakuma", tr(R.string.yk_yumeakuma, "Dream demon: blood red on deep purple"), yumekage = true),
}

enum class DayPart(val label: String) { MORNING(tr(R.string.morning, "Morning")), NOON(tr(R.string.noon, "Noon")), AFTERNOON(tr(R.string.afternoon, "Afternoon")), EVENING(tr(R.string.evening, "Evening")), MIDNIGHT(tr(R.string.midnight, "Midnight")) }

fun dayPartFor(hour: Int): DayPart = when (hour) {
    in 5..10 -> DayPart.MORNING
    in 11..14 -> DayPart.NOON
    in 15..17 -> DayPart.AFTERNOON
    in 18..21 -> DayPart.EVENING
    else -> DayPart.MIDNIGHT
}

fun currentDayPart(): DayPart = dayPartFor(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))

fun DayPart.palette(): MtPalette = when (this) {
    DayPart.MORNING -> Palettes.Morning
    DayPart.NOON -> Palettes.Noon
    DayPart.AFTERNOON -> Palettes.Afternoon
    DayPart.EVENING -> Palettes.Evening
    DayPart.MIDNIGHT -> Palettes.Midnight
}

/** Persisted appearance settings. */
object ThemeSettings {
    private const val PREFS = "mt_appearance"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_AMOLED = "amoled_black"
    private const val KEY_AMBIENT = "ambient_artwork"
    private const val KEY_KANA = "kana_accents"
    private const val KEY_ACCENT = "accent_tone"

    private val _mode = MutableStateFlow(ThemeMode.SYSTEM)
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()
    private val _amoled = MutableStateFlow(false)
    val amoled: StateFlow<Boolean> = _amoled.asStateFlow()
    private val _ambient = MutableStateFlow(true)
    /** Tint the page background with the colour of what's playing (Spotify / Apple Music style). */
    val ambient: StateFlow<Boolean> = _ambient.asStateFlow()
    private val _kana = MutableStateFlow(false) // r33 item 36: kana labels are off for good (English / chosen language only)
    /** Small Japanese accents (kana overlines such as 設定 or 音楽) next to page titles. */
    val kana: StateFlow<Boolean> = _kana.asStateFlow()
    private val _accent = MutableStateFlow(AccentTone.GOLD)
    /** TH-1: accent colour over the chosen theme (gold = the theme's own). */
    val accent: StateFlow<AccentTone> = _accent.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _mode.value = modeFrom(p.getString(KEY_MODE, null))
        _amoled.value = p.getBoolean(KEY_AMOLED, false)
        _ambient.value = p.getBoolean(KEY_AMBIENT, true)
        _kana.value = false
        _accent.value = AccentTone.from(p.getString(KEY_ACCENT, null))
        loaded = true
    }

    /**
     * R19 THEME-1: the saved theme name. The Kasumi glass theme ("GLASS", 1.9.0-2.1.0) was removed (owner
     * 2026-11-23); it was a dark theme, so people who chose it get Tsuki Night, not a light System theme.
     */
    fun modeFrom(saved: String?): ThemeMode = when (saved) {
        null -> ThemeMode.SYSTEM
        "GLASS" -> ThemeMode.DARK
        else -> runCatching { ThemeMode.valueOf(saved) }.getOrDefault(ThemeMode.SYSTEM)
    }

    fun setMode(context: Context, mode: ThemeMode) {
        _mode.value = mode
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode.name).apply()
    }

    fun setAccent(context: Context, tone: AccentTone) {
        _accent.value = tone
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACCENT, tone.name).apply()
    }

    fun setKana(context: Context, enabled: Boolean) {
        _kana.value = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_KANA, enabled).apply()
    }

    fun setAmoled(context: Context, enabled: Boolean) {
        _amoled.value = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AMOLED, enabled).apply()
    }

    fun setAmbient(context: Context, enabled: Boolean) {
        _ambient.value = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AMBIENT, enabled).apply()
    }
}
