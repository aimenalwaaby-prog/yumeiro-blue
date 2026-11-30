/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.l10n

import java.util.Locale

/**
 * R28 item 51: every language and country the platform knows, so no screen asks the user to type a
 * language code. Built from the device's own locale data (ICU on Android), not a hand-made list:
 * languages come from [Locale.getISOLanguages], and a country's languages are the languages the
 * platform has a locale for in that country (India → Hindi, Bengali, Tamil, Telugu, Kannada, …).
 *
 * Codes are ISO 639-1 two-letter codes plus "pt-br" (Brazilian Portuguese), the same codes the
 * subtitle settings already store.
 */
object WorldLanguages {
    data class Language(val code: String, val name: String, val native: String) {
        /** "Tamil · தமிழ்" when the native name differs, otherwise just the name. */
        val label: String get() = if (native.isBlank() || native.equals(name, ignoreCase = true)) name else "$name · $native"
    }

    data class Country(val code: String, val name: String, val languages: List<String>)

    /** Old Java codes that some platforms still return; the picker always shows the current code. */
    private val LEGACY = mapOf("iw" to "he", "in" to "id", "ji" to "yi", "jw" to "jv", "mo" to "ro", "sh" to "sr")

    /** Codes the platform lists that are not spoken languages anyone picks for subtitles. */
    private val SKIP = setOf("vo", "ia", "ie", "io", "la", "cu", "pi", "sa", "ae", "eo")

    /** ISO 639-2 bibliographic (B) forms where they differ from [Locale.getISO3Language]'s T form (OpenSubtitles uses B). */
    private val ISO3_B = mapOf(
        "fra" to "fre", "deu" to "ger", "zho" to "chi", "nld" to "dut", "ces" to "cze", "ell" to "gre", "fas" to "per",
        "msa" to "may", "ron" to "rum", "slk" to "slo", "sqi" to "alb", "hye" to "arm", "eus" to "baq", "kat" to "geo",
        "isl" to "ice", "mkd" to "mac", "mri" to "mao", "mya" to "bur", "bod" to "tib", "cym" to "wel",
    )

    fun canonical(code: String): String {
        val c = code.trim().lowercase(Locale.ROOT).replace('_', '-')
        if (c == "pt-br" || c == "pob") return "pt-br"
        val base = c.substringBefore('-')
        return LEGACY[base] ?: base
    }

    private fun localeOf(code: String): Locale = if (code == "pt-br") Locale.forLanguageTag("pt-BR") else Locale.forLanguageTag(code)

    /** The language's name in [display] (the app language by default). */
    fun name(code: String, display: Locale = Locale.getDefault()): String {
        val l = localeOf(canonical(code))
        val n = if (code.equals("pt-br", true)) l.getDisplayName(display) else l.getDisplayLanguage(display)
        return n.takeIf { it.isNotBlank() && !it.equals(code, true) }?.replaceFirstChar { it.titlecase(display) } ?: code
    }

    /** English name, for AI prompts and logs. */
    fun englishName(code: String): String = name(code, Locale.ENGLISH)

    fun native(code: String): String {
        val l = localeOf(canonical(code))
        val n = if (code.equals("pt-br", true)) l.getDisplayName(l) else l.getDisplayLanguage(l)
        return n.replaceFirstChar { it.titlecase(l) }
    }

    /** ISO 639-2/B three-letter code ("fre", "ger", "tam"), for the local player's OpenSubtitles search. */
    fun iso3(code: String): String {
        val c = canonical(code)
        if (c == "pt-br") return "pob"
        val t = runCatching { localeOf(c).isO3Language }.getOrDefault("")
        return ISO3_B[t] ?: t.ifBlank { c }
    }

    /** ISO 639-2 (B or T) → two-letter code; unknown codes come back unchanged. */
    fun fromIso3(code3: String): String {
        val c = code3.trim().lowercase(Locale.ROOT)
        if (c == "pob") return "pt-br"
        if (c.length != 3) return canonical(c)
        return iso3Index[c] ?: c
    }

    private val iso3Index: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for (code in codes) {
            if (code == "pt-br") continue // "por" is Portuguese; Brazilian is "pob"
            val t = runCatching { localeOf(code).isO3Language }.getOrDefault("")
            if (t.isNotBlank()) { m[t] = code; ISO3_B[t]?.let { m[it] = code } }
        }
        m
    }

    /** Every language code, deduplicated, with "pt-br" next to "pt". */
    val codes: List<String> by lazy {
        val out = LinkedHashSet<String>()
        for (raw in Locale.getISOLanguages()) {
            val c = canonical(raw)
            if (c.length !in 2..3 || c in SKIP) continue
            out += c
        }
        // Languages the platform has locales for but which have no two-letter code (Filipino, Santali, …).
        for (l in Locale.getAvailableLocales()) {
            val c = canonical(l.language)
            if (c.length in 2..3 && c !in SKIP) out += c
        }
        val list = out.toMutableList()
        val pt = list.indexOf("pt")
        if (pt >= 0) list.add(pt + 1, "pt-br")
        list
    }

    /** All languages, sorted by name in [display]. */
    fun all(display: Locale = Locale.getDefault()): List<Language> =
        codes.map { Language(it, name(it, display), native(it)) }
            .filter { it.name != it.code } // the platform has no name for it: not worth showing
            .sortedWith(compareBy(java.text.Collator.getInstance(display)) { it.name })

    /** Country code → languages with a locale there, most used first (the platform's own order). */
    private val byCountry: Map<String, List<String>> by lazy {
        val m = LinkedHashMap<String, LinkedHashSet<String>>()
        for (l in Locale.getAvailableLocales()) {
            val country = l.country
            if (country.length != 2 || l.language.isBlank()) continue
            val c = if (l.language == "pt" && country == "BR") "pt-br" else canonical(l.language)
            if (c in SKIP) continue
            m.getOrPut(country) { LinkedHashSet() } += c
        }
        m.mapValues { it.value.toList() }
    }

    /** Every country that has at least one language, sorted by name in [display]. */
    fun countries(display: Locale = Locale.getDefault()): List<Country> =
        Locale.getISOCountries().mapNotNull { cc ->
            val langs = byCountry[cc].orEmpty()
            if (langs.isEmpty()) return@mapNotNull null
            val n = Locale("", cc).getDisplayCountry(display)
            if (n.isBlank() || n == cc) null else Country(cc, n, sortLocalFirst(langs))
        }.sortedWith(compareBy(java.text.Collator.getInstance(display)) { it.name })

    /** English last in a country list (it is everywhere); the local languages come first. */
    private fun sortLocalFirst(langs: List<String>): List<String> = langs.filter { it != "en" } + langs.filter { it == "en" }

    fun languagesOf(country: String): List<String> = sortLocalFirst(byCountry[country.uppercase(Locale.ROOT)].orEmpty())

    /**
     * Languages matching [query]: by name (in the app language or English), native name or code, and every
     * language of a country whose name matches ("india" lists Hindi, Tamil, Telugu, …).
     */
    fun search(query: String, display: Locale = Locale.getDefault(), allowed: Set<String>? = null): List<Language> {
        val pool = all(display).filter { allowed == null || it.code in allowed }
        val q = query.trim().lowercase(display)
        if (q.isEmpty()) return pool
        val direct = pool.filter { l ->
            l.name.lowercase(display).contains(q) || l.native.lowercase(display).contains(q) || l.code == q ||
                englishName(l.code).lowercase(Locale.ENGLISH).contains(q)
        }
        val viaCountry = countries(display).filter { c ->
            c.name.lowercase(display).contains(q) || c.code.equals(q, ignoreCase = true) ||
                Locale("", c.code).getDisplayCountry(Locale.ENGLISH).lowercase(Locale.ENGLISH).contains(q)
        }.flatMap { it.languages }.toSet()
        val extra = pool.filter { it.code in viaCountry && it !in direct }
        return direct + extra
    }
}
