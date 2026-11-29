/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.l10n

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * F2 (Beta Group S, audits/AUDIT_S.md): the app's language. Fully offline (only translations shipped in the APK, no
 * translation service). Follows the device language by default; a person can pick another in Settings › Appearance ›
 * Language, and the pick is kept. Android 13+ also shows and changes it in the system's per-app language settings
 * (res/xml/locales_config.xml), and both stay in sync. The chosen locale drives text, right-to-left layout, plurals
 * and dates/numbers ([Locale.setDefault]). Missing strings fall back to English (values/strings.xml).
 */
object AppLanguage {
    private const val PREFS = "mt_language"
    private const val KEY = "tag"
    private const val KEY_REOPEN = "reopen_settings"

    /**
     * R28-24: every interface language and regional variant (BCP 47 [tag]); tools/l10n/locales.py is the same list
     * with the Android folders. [family] groups the variants of one language in the picker. Strings a variant does not
     * word differently come from its family's base folder, and anything still missing from English, so a screen never
     * shows a key. How much of each language is translated is measured at build time ([Coverage]).
     */
    data class Lang(
        val tag: String, val native: String, val english: String, val family: String,
        val rtl: Boolean = false,
    ) {
        /** Kept for callers from before R28-24: true when every string is translated (see [Coverage]). */
        val complete: Boolean get() = Coverage.percent(tag) >= 100
    }

    val SHIPPED: List<Lang> = listOf(
        Lang("en", "English", "English", "en"),
        Lang("en-US", "English (United States)", "English (US)", "en"),
        Lang("en-GB", "English (United Kingdom)", "English (UK)", "en"),
        Lang("en-AU", "English (Australia)", "English (Australia)", "en"),
        Lang("en-CA", "English (Canada)", "English (Canada)", "en"),
        Lang("bn", "বাংলা (বাংলাদেশ)", "Bangla (Bangladesh)", "bn"),
        Lang("bn-IN", "বাংলা (পশ্চিমবঙ্গ)", "Bangla (West Bengal)", "bn"),
        // R28-24: Bangla in Latin letters, written out from the reviewed Bangla (tools/l10n/banglish.py).
        Lang("bn-Latn", "Banglish", "Banglish", "bn"),
        Lang("ar", "العربية (الفصحى)", "Arabic (Modern Standard)", "ar", rtl = true),
        Lang("ar-EG", "العربية (مصر)", "Arabic (Egypt)", "ar", rtl = true),
        Lang("ar-SA", "العربية (السعودية والخليج)", "Arabic (Saudi Arabia, Gulf)", "ar", rtl = true),
        Lang("ar-MA", "العربية (المغرب العربي)", "Arabic (Maghreb)", "ar", rtl = true),
        Lang("fr", "Français (France)", "French (France)", "fr"),
        Lang("fr-CA", "Français (Canada)", "French (Canada)", "fr"),
        Lang("hi", "हिन्दी", "Hindi", "hi"),
        Lang("hi-Latn", "Hinglish", "Hinglish (Hindi in Latin letters)", "hi"),
        Lang("ur", "اردو (پاکستان)", "Urdu (Pakistan)", "ur", rtl = true),
        Lang("ur-IN", "اردو (بھارت)", "Urdu (India)", "ur", rtl = true),
        Lang("ur-Latn", "Roman Urdu", "Roman Urdu (Urdu in Latin letters)", "ur"),
        Lang("es", "Español (España)", "Spanish (Spain)", "es"),
        Lang("es-419", "Español (Latinoamérica)", "Spanish (Latin America)", "es"),
        Lang("pt", "Português (Brasil)", "Portuguese (Brazil)", "pt"),
        Lang("pt-PT", "Português (Portugal)", "Portuguese (Portugal)", "pt"),
        Lang("de", "Deutsch", "German", "de"),
        Lang("it", "Italiano", "Italian", "it"),
        Lang("ru", "Русский", "Russian", "ru"),
        Lang("uk", "Українська", "Ukrainian", "uk"),
        Lang("pl", "Polski", "Polish", "pl"),
        Lang("nl", "Nederlands", "Dutch", "nl"),
        Lang("tr", "Türkçe", "Turkish", "tr"),
        Lang("fa", "فارسی", "Persian", "fa", rtl = true),
        Lang("zh-Hans", "简体中文", "Chinese (Simplified)", "zh"),
        Lang("zh-Hant", "繁體中文（台灣）", "Chinese (Traditional, Taiwan)", "zh"),
        Lang("zh-Hant-HK", "繁體中文（香港）", "Chinese (Traditional, Hong Kong)", "zh"),
        Lang("ja", "日本語", "Japanese", "ja"),
        Lang("ko", "한국어", "Korean", "ko"),
        Lang("id", "Bahasa Indonesia", "Indonesian", "id"),
        Lang("ms", "Bahasa Melayu", "Malay", "ms"),
        Lang("th", "ไทย", "Thai", "th"),
        Lang("vi", "Tiếng Việt", "Vietnamese", "vi"),
    )

    /** Languages a person can pick now: English, and every other one with translated text in the APK. */
    fun available(): List<Lang> = SHIPPED.filter { it.family == "en" || Coverage.percent(it.tag) > 0 }

    @Volatile private var cached: String? = null

    /** The saved pick: a BCP-47 tag, or "" to follow the device. */
    fun saved(context: Context): String {
        cached?.let { return it }
        var tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            // A change made in Android's own per-app language page wins (it is the person's latest choice).
            val sys = context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales
            val sysTag = if (sys == null || sys.isEmpty) "" else sys[0].toLanguageTag()
            if (sysTag != tag) { tag = normalize(sysTag); store(context, tag) }
        }
        cached = tag
        return tag
    }

    /**
     * The shipped language closest to a BCP 47 [tag] (device or system per-app setting), or "" (follow the device).
     * Exact match first; then the region's usual variant (es-MX → es-419, zh-TW → zh-Hant, zh-HK → zh-Hant-HK,
     * pt-AO → pt-PT, en-NZ → en-GB, ar-AE → ar-SA, ar-DZ → ar-MA); then the script (hi-Latn); then the language. Pure.
     */
    fun normalize(tag: String): String {
        if (tag.isBlank()) return ""
        val parts = tag.replace('_', '-').split('-').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        var lang = parts[0].lowercase()
        if (lang == "in") lang = "id"
        val script = parts.drop(1).firstOrNull { it.length == 4 && it.all(Char::isLetter) }?.let { it.lowercase().replaceFirstChar(Char::uppercase) }
        val region = parts.drop(1).firstOrNull { (it.length == 2 && it.all(Char::isLetter)) || (it.length == 3 && it.all(Char::isDigit)) }?.uppercase()
        fun has(t: String) = SHIPPED.any { it.tag == t }
        val full = listOfNotNull(lang, script, region).joinToString("-")
        SHIPPED.firstOrNull { it.tag.equals(full, true) }?.let { return it.tag }
        val pick: String? = when (lang) {
            "zh" -> when {
                region in setOf("HK", "MO") -> "zh-Hant-HK"
                script == "Hant" || region == "TW" -> "zh-Hant"
                else -> "zh-Hans"
            }
            "es" -> if (region == null || region == "ES") "es" else "es-419"
            "pt" -> if (region != null && region != "BR") "pt-PT" else "pt"
            "en" -> when (region) {
                null -> "en"; "US", "PR", "PH" -> "en-US"; "CA" -> "en-CA"; "AU", "NZ" -> "en-AU"; else -> "en-GB"
            }
            "fr" -> if (region == "CA") "fr-CA" else "fr"
            "ar" -> when (region) {
                "EG", "SD" -> "ar-EG"
                "SA", "AE", "KW", "QA", "BH", "OM", "YE" -> "ar-SA"
                "MA", "DZ", "TN", "LY", "MR" -> "ar-MA"
                else -> "ar"
            }
            "bn" -> if (script == "Latn") "bn-Latn" else if (region == "IN") "bn-IN" else "bn"
            "hi" -> if (script == "Latn") "hi-Latn" else "hi"
            "ur" -> if (script == "Latn") "ur-Latn" else if (region == "IN") "ur-IN" else "ur"
            else -> null
        }
        if (pick != null && has(pick)) return pick
        return if (has(lang)) lang else ""
    }

    private fun store(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
    }

    /** Saves [tag] ("" = device language) and restarts the app in it (see [restartInto]). */
    fun set(context: Context, tag: String) {
        val t = normalize(tag)
        cached = t
        store(context, t)
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
                if (t.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(t)
        }
        // F19: a restart, so text made once per process is in the new language too (see Tr). Settings open again.
        if (Tr.staleFor(t)) restartInto(context)
    }

    /** Restarts the app and opens Settings again (the page the language was picked on). */
    fun restartInto(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_REOPEN, true).commit()
        dev.asfakul.yumeiro.backup.Restart.now(context)
    }

    /** True once after [restartInto]: the shell opens Settings. */
    fun takeReopenSettings(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean(KEY_REOPEN, false)) return false
        p.edit().putBoolean(KEY_REOPEN, false).apply()
        return true
    }

    /** The locale the interface uses now: the pick, or the device's first language. */
    fun current(context: Context): Locale {
        val t = saved(context)
        return if (t.isEmpty()) deviceLocale() else Locale.forLanguageTag(t)
    }

    fun deviceLocale(): Locale = android.content.res.Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()

    /** [base] in the picked language (Activity and Application contexts). Device language: [base] unchanged. */
    fun wrap(base: Context): Context {
        val t = saved(base)
        // Back to the device language: undo an earlier pick's default locale (dates, numbers) without a restart.
        if (t.isEmpty()) { Locale.setDefault(deviceLocale()); return base }
        val locale = Locale.forLanguageTag(t)
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLocales(LocaleList(locale))
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }

    /** For tests: forget the cached pick. */
    internal fun resetCache() { cached = null }
}
