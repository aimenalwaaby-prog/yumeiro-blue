/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.RepoFormats
import dev.asfakul.yumeiro.sources.ecosystem.ZangetsuAdapter
import dev.asfakul.yumeiro.sources.ecosystem.ZangetsuManifestParser
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R28 item 19: the Zangetsu index.json parser and the pure mapping of what a source returns. */
class R28ZangetsuTest {
    private val index = """{"name":"Zangetsu Providers","description":"d","sources":[
        {"id":"hianime","name":"HiAnime","version":"1.2.0","type":"anime","lang":"en","file":"providers/hianime.js","logo":"logos/h.png"},
        {"id":"../evil","name":"Evil","version":"1","type":"movie","lang":"en","file":"https://cdn.example/e.js"},
        {"id":"adult","name":"Adult","version":"1","type":"movie","lang":"en","file":"providers/a.js","nsfw":true}]}"""

    @Test fun indexJsonIsAZangetsuRepo() {
        val url = "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json"
        val r = RepoFormats.parse(index, url)!!
        assertEquals(SourceHub.Ecosystem.ZANGETSU, r.ecosystem)
        assertEquals("Zangetsu Providers", r.name)
        val h = r.plugins[0]
        assertEquals("https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/providers/hianime.js", h.files[ZangetsuManifestParser.FILE])
        assertEquals("https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/logos/h.png", h.icon)
        assertEquals(listOf("anime"), h.types)
        assertEquals("ids can't climb out of the plugin folder", "_evil", r.plugins[1].id)
        assertTrue("adult sources wait for the 18+ switch", r.plugins[2].adult && !r.plugins[2].disabled)
    }

    @Test fun nuvioAndSkyStillParseAsBefore() {
        assertEquals(SourceHub.Ecosystem.NUVIO, RepoFormats.parse("""{"name":"n","scrapers":[{"id":"x","filename":"x.js"}]}""", "https://h/m.json")!!.ecosystem)
        assertEquals(SourceHub.Ecosystem.CLOUDSTREAM, RepoFormats.parse("""{"name":"c","pluginLists":["p.json"]}""", "https://h/r.json")!!.ecosystem)
    }

    @Test fun homeRowsAndItems() {
        val rows = ZangetsuAdapter.homeOf(RepoFormats.json.parseToJsonElement(
            """[{"title":"Top","items":[{"id":"1","title":"A","url":"a","cover":"c.jpg","type":"anime"},{"id":"1","title":"A","url":"a"}]},{"title":"None","items":[]}]"""), TvType.Movie)
        assertEquals(1, rows.size)
        assertEquals("Top", rows[0].first)
        assertEquals("duplicates dropped", 1, rows[0].second.size)
        assertEquals(TvType.Anime, rows[0].second[0].type)
        assertEquals("c.jpg", rows[0].second[0].poster)
    }

    @Test fun subAndDubEpisodesMerge() {
        val eps = ZangetsuAdapter.episodesOf(RepoFormats.json.parseToJsonElement(
            """[{"id":"sub:1","number":1,"url":"s1"},{"id":"sub:2","number":2,"url":"s2"},{"id":"dub:1","number":1,"url":"d1"}]"""))
        val m = ZangetsuAdapter.mergeAudio(eps)
        assertEquals(listOf(1, 2), m.map { it.ep.number })
        assertEquals(listOf("s1", "d1"), m[0].urls)
        val data = ZangetsuAdapter.dataOf(m[0].urls)
        assertEquals(listOf("s1", "d1"), ZangetsuAdapter.urlsOf(data))
        assertEquals(listOf("s2"), ZangetsuAdapter.urlsOf(ZangetsuAdapter.dataOf(m[1].urls)))
    }

    @Test fun streams() {
        fun s(j: String) = ZangetsuAdapter.streamOf(RepoFormats.json.parseToJsonElement(j) as JsonObject, "Src")
        val ok = s("""{"url":"https://h/x/master.m3u8?v=1","quality":"1080p","container":"hls","kind":"dub","headers":{"Referer":"https://r/"},"subtitles":[{"url":"https://h/e.vtt","label":"English"}]}""") as ZangetsuAdapter.Stream.Ok
        assertEquals(ExtractorLinkType.M3U8, ok.type)
        assertEquals(1080, ok.quality)
        assertEquals("https://r/", ok.headers["Referer"])
        assertTrue(ok.label, ok.label.contains("Dub"))
        assertEquals(listOf("English" to "https://h/e.vtt"), ok.subtitles)
        assertEquals(ExtractorLinkType.VIDEO, (s("""{"url":"https://h/a.mp4","container":"mp4"}""") as ZangetsuAdapter.Stream.Ok).type)
        assertTrue(s("""{"url":"magnet:?xt=urn:btih:1"}""") is ZangetsuAdapter.Stream.Skip)
        assertTrue(s("""{"url":"file:///sdcard/x"}""") is ZangetsuAdapter.Stream.Skip)
    }
}
