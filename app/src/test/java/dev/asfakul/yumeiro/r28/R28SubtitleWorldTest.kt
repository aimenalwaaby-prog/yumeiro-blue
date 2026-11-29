/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.l10n.WorldLanguages
import dev.asfakul.yumeiro.online.subtitles.FreeSubtitles
import dev.asfakul.yumeiro.online.subtitles.SubtitleHit
import dev.asfakul.yumeiro.online.subtitles.SubtitleHub
import dev.asfakul.yumeiro.online.subtitles.SubtitleLanguages
import dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * R28 item 51: every language and country instead of a typed code, subtitle translation into any language, and
 * keyless subtitle sites. Fixtures are real answers saved from the sites on 2026-11-30 (Breaking Bad S01E02).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R28SubtitleWorldTest {
    private fun fx(n: String) = requireNotNull(javaClass.classLoader!!.getResource("fixtures/r28subs/$n")).readText()

    @Test fun everyLanguageIsListed() {
        val codes = WorldLanguages.codes
        assertTrue("many languages (${codes.size})", codes.size >= 150)
        for (c in listOf("en", "bn", "hi", "ta", "te", "kn", "ml", "mr", "gu", "pa", "ur", "sw", "am", "yo", "zu", "pt-br")) assertTrue(c, c in codes)
        assertEquals(codes.size, codes.toSet().size)
        assertFalse("old Java code never shown", "iw" in codes)
        val names = WorldLanguages.all(Locale.ENGLISH).associate { it.code to it.name }
        assertEquals("Tamil", names["ta"])
        assertEquals("Kannada", names["kn"])
        assertTrue(WorldLanguages.native("ta").startsWith("தமிழ்"))
    }

    @Test fun countriesHaveTheirLanguages() {
        val india = WorldLanguages.languagesOf("IN")
        for (c in listOf("hi", "bn", "ta", "te", "kn", "ml", "mr", "gu", "pa", "ur")) assertTrue("India has $c: $india", c in india)
        assertEquals("English last: $india", "en", india.last())
        assertTrue("pt-br" in WorldLanguages.languagesOf("BR"))
        assertTrue("sw" in WorldLanguages.languagesOf("KE"))
        val countries = WorldLanguages.countries(Locale.ENGLISH)
        assertTrue("countries (${countries.size})", countries.size >= 150)
        assertTrue(countries.any { it.code == "IN" && it.name == "India" })
    }

    @Test fun searchByNameNativeCodeOrCountry() {
        val en = Locale.ENGLISH
        assertEquals("ta", WorldLanguages.search("tamil", en).first().code)
        assertEquals("ta", WorldLanguages.search("தமிழ்", en).first().code)
        assertTrue(WorldLanguages.search("kn", en).any { it.code == "kn" })
        val india = WorldLanguages.search("india", en).map { it.code }
        for (c in listOf("hi", "ta", "te", "kn")) assertTrue("search india finds $c: $india", c in india)
        assertTrue(WorldLanguages.search("zzzz-nothing", en).isEmpty())
        // Limited to an engine's languages.
        assertEquals(listOf("ta"), WorldLanguages.search("tamil", en, setOf("ta", "hi")).map { it.code })
    }

    @Test fun threeLetterCodes() {
        assertEquals("fre", WorldLanguages.iso3("fr"))
        assertEquals("ger", WorldLanguages.iso3("de"))
        assertEquals("tam", WorldLanguages.iso3("ta"))
        assertEquals("pob", WorldLanguages.iso3("pt-br"))
        assertEquals("de", WorldLanguages.fromIso3("ger"))
        assertEquals("de", WorldLanguages.fromIso3("deu"))
        assertEquals("kn", WorldLanguages.fromIso3("kan"))
        assertEquals("pt-br", WorldLanguages.fromIso3("pob"))
        assertEquals("pt", WorldLanguages.fromIso3("por"))
        assertEquals("he", WorldLanguages.canonical("iw"))
        // The subtitle sites' normaliser now knows every three-letter code, not only its old table.
        assertEquals("sw", SubtitleLanguages.normalize("swa"))
        assertEquals("gu", SubtitleLanguages.normalize("guj"))
    }

    @Test fun translationOffersEveryLanguage() {
        val ai = SubtitleTranslate.targets(SubtitleTranslate.Engine.AI)
        assertTrue("AI targets (${ai.size})", ai.size >= 150)
        for (c in listOf("ta", "te", "kn", "sw", "am", "yo")) assertTrue(c, c in ai)
        assertFalse("en" in ai)
        assertTrue(SubtitleTranslate.supports(SubtitleTranslate.Engine.AI, "yo"))
        assertTrue(SubtitleTranslate.aiRequest(listOf("Hi."), "ta", "Show").system.contains("into Tamil"))
        assertTrue(SubtitleTranslate.aiRequest(listOf("Hi."), "bn", "Show").system.contains("Bengali"))
    }

    @Test fun openSubtitlesV3Parses() {
        val hits = FreeSubtitles.parseOsV3(fx("os_v3_series.json"))
        assertEquals(87, hits.size)
        assertTrue(hits.all { it.provider == FreeSubtitles.OS_V3 && it.url!!.startsWith("https://") })
        val langs = hits.map { it.language }.toSet()
        for (c in listOf("es", "ro", "hr", "fr", "pl", "en", "tr", "he", "cs", "pt", "pt-br", "nl", "el", "ar", "fa")) assertTrue("$c in $langs", c in langs)
        assertEquals(11, hits.count { it.language == "es" })
        assertTrue(hits.all { it.release.isNotBlank() })
        assertEquals("https://opensubtitles-v3.strem.io/subtitles/series/tt0903747:1:2.json", FreeSubtitles.osV3Url("tt0903747", 1, 2))
        assertEquals("https://opensubtitles-v3.strem.io/subtitles/movie/tt0111161.json", FreeSubtitles.osV3Url("tt0111161", null, null))
        assertTrue(FreeSubtitles.parseOsV3("not json").isEmpty())
    }

    @Test fun subtitleCatParses() {
        val rel = FreeSubtitles.parseCatSearch(fx("subtitlecat_search.html"))
        assertTrue("releases ${rel.size}", rel.size >= 3)
        val first = rel.first()
        assertTrue(first.name, first.name.startsWith("Breaking.bad.S01E02"))
        assertEquals("Portuguese", first.original)
        assertTrue(FreeSubtitles.matches(first.name, "Breaking Bad", 1, 2))
        assertFalse(FreeSubtitles.matches(first.name, "Breaking Bad", 1, 3))
        assertFalse(FreeSubtitles.matches(first.name, "Better Call Saul", null, null))
        val files = FreeSubtitles.parseCatPage(fx("subtitlecat_page.html"), first)
        assertTrue("files ${files.size}", files.isNotEmpty())
        assertTrue(files.all { it.url!!.startsWith("https://www.subtitlecat.com/subs/") && ' ' !in it.url!! })
        val ar = files.first { it.language == "ar" }
        assertTrue("Arabic is a machine translation of the Portuguese file", ar.machine)
        assertEquals("pt", FreeSubtitles.originalCode("Portuguese"))
        assertEquals("pt-br", FreeSubtitles.originalCode("Portuguese (Brazilian)"))
    }

    @Test fun imdbIdFromSuggestions() {
        assertEquals("tt0903747", FreeSubtitles.pickImdb(fx("imdb_suggest.json"), "Breaking Bad", null, true))
        assertEquals(null, FreeSubtitles.pickImdb(fx("imdb_suggest.json"), "Some Other Show", null, true))
    }

    @Test fun filtersAndLanguageMatch() {
        val hits = listOf(
            SubtitleHit("OpenSubtitles v3", "1", "ta", "a"),
            SubtitleHit("SubtitleCat", "2", "ta", "b", machine = true),
            SubtitleHit("OpenSubtitles v3", "3", "hi", "c", hearingImpaired = true),
            SubtitleHit("SubDL", "4", "fr", "d"),
        )
        val india = WorldLanguages.languagesOf("IN").toSet()
        assertEquals(listOf("1", "3", "2"), SubtitleHub.filter(hits, india, null, false, false).map { it.id })
        assertEquals(listOf("1", "3"), SubtitleHub.filter(hits, india, null, false, true).map { it.id })
        assertEquals(listOf("1", "2"), SubtitleHub.filter(hits, india, null, true, false).map { it.id })
        assertEquals(listOf("4"), SubtitleHub.filter(hits, null, "SubDL", false, false).map { it.id })
        // Machine translations sort after people's subtitles.
        val mixed = listOf(SubtitleHit("SubtitleCat", "m", "ta", "x", machine = true), SubtitleHit("OpenSubtitles v3", "p", "ta", "y"))
        assertEquals(listOf("p", "m"), SubtitleHub.filter(mixed, null, null, false, false).map { it.id })
        assertTrue(SubtitleHub.sameLanguage("iw", "he"))
        assertFalse(SubtitleHub.sameLanguage("pt", "pt-br"))
        assertEquals(listOf(FreeSubtitles.OS_V3, FreeSubtitles.SUBTITLECAT), SubtitleHub.all().take(2))
    }
}
