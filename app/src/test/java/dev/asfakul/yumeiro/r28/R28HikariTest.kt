/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import com.hikari.ext.HikariEpisode
import com.hikari.ext.HikariMedia
import com.hikari.ext.HikariMediaType
import com.hikari.ext.HikariStream
import com.hikari.ext.HikariSubtitle
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.HikariAdapter
import dev.asfakul.yumeiro.sources.ecosystem.HikariRepoParser
import dev.asfakul.yumeiro.sources.ecosystem.RepoFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R28 item 19: the Hikari repo.json parser, 18+ classification and the pure mapping of what an extension returns. */
class R28HikariTest {
    private val repo = """{"name":"Hikari Extensions","description":"Official .hiki extensions for Hikari.","plugins":[
        {"name":"JustAnime","description":"d","url":"https://github.com/codegeasse1/hikari-extensions/releases/download/continuous/justanime.hiki","version":7,"fileHash":"sha256-40c693f21069eb85504b72a9bd7d8ba7728f340577ce5e36eeef34e21691961b","tvTypes":["series"]},
        {"name":"anime-AniKoto","description":"Native CloudStream .cs3 extension","url":"https://github.com/codegeasse1/hikari-extensions/releases/download/continuous/anime-AniKoto.cs3","version":1,"tvTypes":["movie"]},
        {"name":"Phisher","url":"https://github.com/codegeasse1/hikari-extensions/releases/download/continuous/phisher.hiki","version":1,"tvTypes":["movie"]},
        {"name":"51CG","url":"https://github.com/codegeasse1/hikari-extensions/releases/download/continuous/51cg.hiki","version":7,"tvTypes":["movie"]},
        {"name":"HentaiHaven","url":"https://github.com/codegeasse1/hikari-extensions/releases/download/continuous/hentaihaven.hiki","version":1,"tvTypes":["series"]}]}"""

    @Test fun repoJsonIsAHikariRepo() {
        val r = RepoFormats.parse(repo, "https://raw.githubusercontent.com/codegeasse1/hikari-extensions/builds/repo.json")!!
        assertEquals(SourceHub.Ecosystem.HIKARI, r.ecosystem)
        assertEquals("Hikari Extensions", r.name)
        val j = r.plugins.first { it.id == "justanime" }
        assertEquals("https://github.com/codegeasse1/hikari-extensions/releases/download/continuous/justanime.hiki", j.files[HikariRepoParser.FILE])
        assertEquals("40c693f21069eb85504b72a9bd7d8ba7728f340577ce5e36eeef34e21691961b", j.sha256)
        assertFalse(j.disabled || j.adult)
        assertTrue("a .cs3 entry isn't offered here", r.plugins.first { it.name == "anime-AniKoto" }.disabled)
        assertTrue("a bundle isn't offered", r.plugins.first { it.id == "phisher" }.disabled)
        assertTrue("curated 18+ id", r.plugins.first { it.id == "51cg" }.adult)
        assertTrue("18+ by name", r.plugins.first { it.id == "hentaihaven" }.adult)
    }

    @Test fun otherFormatsStillParse() {
        assertEquals(SourceHub.Ecosystem.CLOUDSTREAM, RepoFormats.parse("""{"name":"c","pluginLists":["p.json"]}""", "https://h/r.json")!!.ecosystem)
        assertEquals(SourceHub.Ecosystem.NUVIO, RepoFormats.parse("""{"name":"n","scrapers":[{"id":"x","filename":"x.js"}]}""", "https://h/m.json")!!.ecosystem)
    }

    @Test fun mediaAndEpisodeRoundTrip() {
        val m = HikariMedia("tt1", "Solo Leveling", HikariMediaType.SERIES, posterUrl = "p.jpg", year = 2024, rawType = "anime")
        val back = HikariAdapter.decode(HikariAdapter.encode(m))
        assertEquals(listOf("tt1", "Solo Leveling", "p.jpg", "anime"), listOf(back.id, back.title, back.posterUrl, back.rawType))
        assertEquals(2024, back.year)
        assertEquals(HikariMediaType.SERIES, back.type)
        assertEquals(TvType.Anime, HikariAdapter.tvTypeOf(back.type, back.rawType))
        val (m2, e) = HikariAdapter.decodeEpisode(HikariAdapter.encodeEpisode(m, HikariEpisode(3, "ep-3", "Three", season = 2)))
        assertEquals("tt1", m2.id)
        assertEquals(listOf(3, 2), listOf(e!!.number, e.season))
        assertEquals("ep-3", e.id)
        assertEquals(null, HikariAdapter.decodeEpisode(HikariAdapter.encodeEpisode(m, null)).second)
    }

    @Test fun streamRules() {
        val ok = HikariAdapter.streamOf(HikariStream("HD 1080p", "https://cdn.x/a/master.m3u8?t=1", mapOf("Referer" to "https://x/"), listOf(HikariSubtitle("English", "https://x/en.vtt"))), "JustAnime")
        ok as HikariAdapter.Stream.Ok
        assertEquals(ExtractorLinkType.M3U8, ok.type)
        assertEquals(1080, ok.quality)
        assertEquals("https://x/", ok.headers["Referer"])
        assertEquals(listOf("English" to "https://x/en.vtt"), ok.subtitles)
        assertEquals(ExtractorLinkType.DASH, (HikariAdapter.streamOf(HikariStream("d", "https://x/m.mpd"), "s") as HikariAdapter.Stream.Ok).type)
        assertEquals("JustAnime", (HikariAdapter.streamOf(HikariStream("", "https://x/v.mp4"), "JustAnime") as HikariAdapter.Stream.Ok).label)
        assertTrue(HikariAdapter.streamOf(HikariStream("t", "magnet:?xt=1", isTorrent = true), "s") is HikariAdapter.Stream.Skip)
        assertTrue(HikariAdapter.streamOf(HikariStream("y", ytId = "abc"), "s") is HikariAdapter.Stream.Skip)
        assertTrue(HikariAdapter.streamOf(HikariStream("e", "https://x/page", externalUrl = true), "s") is HikariAdapter.Stream.Skip)
        assertTrue(HikariAdapter.streamOf(HikariStream("f", "file:///sdcard/x"), "s") is HikariAdapter.Stream.Skip)
    }
}
