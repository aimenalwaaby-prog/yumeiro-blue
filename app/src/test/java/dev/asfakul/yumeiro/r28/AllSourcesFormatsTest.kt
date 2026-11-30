/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.UniversalAdd
import dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter
import dev.asfakul.yumeiro.sources.ecosystem.SoraModuleParser
import dev.asfakul.yumeiro.sources.novel.LNode
import dev.asfakul.yumeiro.sources.novel.LegadoRules
import dev.asfakul.yumeiro.sources.novel.LegadoSource
import dev.asfakul.yumeiro.sources.novel.LegadoUnsupported
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R28 item 39: Sora modules (video / manga / novel), Legado book sources and LNReader lists are recognised, parsed
 * and mapped. Answers follow the shapes in SoraDev's README (MIT) and Legado's book source template; no code copied.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AllSourcesFormatsTest {
    private fun j(s: String) = Json.parseToJsonElement(s)

    private val video = "export async function searchResults(k){}\nexport async function extractDetails(u){}\nexport async function extractEpisodes(u){}\nexport async function extractStreamUrl(u){}"
    private val manga = "async function searchResults(k,p){}\nasync function extractDetails(u){}\nasync function extractChapters(u){}\nasync function extractImages(u){}"
    private val novel = "async function searchResults(k){}\nasync function extractDetails(u){}\nasync function extractChapters(u){}\nasync function extractText(u){}"

    @Test fun r28_39_soraKindFromFunctions() {
        assertEquals(SoraAdapter.Kind.VIDEO, SoraAdapter.kindOf(video))
        assertEquals(SoraAdapter.Kind.MANGA, SoraAdapter.kindOf(manga))
        assertEquals(SoraAdapter.Kind.NOVEL, SoraAdapter.kindOf(novel))
        assertEquals(SoraAdapter.Kind.MANGA, SoraAdapter.kindOf("function searchResults(){}", "manga"))
        assertEquals(SoraAdapter.Kind.VIDEO, SoraAdapter.kindOf("function searchResults(){}", null))
    }

    @Test fun r28_39_soraExportsStripped() {
        val s = SoraAdapter.scriptOf(video + "\nexport default searchResults;")
        assertTrue(s, !Regex("\\bexport\\b").containsMatchIn(s))
        assertTrue(s.contains("async function extractStreamUrl"))
    }

    @Test fun r28_39_soraManifestParsed() {
        val one = j("""{"sourceName":"Demo","iconUrl":"icon.png","author":{"name":"a"},"version":"1.2.0","language":"English","streamType":"HLS","quality":"1080p","baseUrl":"https://demo.example/","searchBaseUrl":"https://demo.example/s?q=%s","scriptUrl":"demo.js","asyncJS":true,"type":"anime"}""")
        assertTrue(SoraModuleParser.accepts(one))
        val r = SoraModuleParser.parse(one, "https://cdn.example/mods/demo.json")
        assertEquals(SourceHub.Ecosystem.SORA, r.ecosystem)
        val p = r.plugins.single()
        assertEquals("1.2.0", p.version)
        assertEquals("https://cdn.example/mods/demo.js", p.files[SoraModuleParser.FILE])
        assertEquals("https://cdn.example/mods/icon.png", p.icon)
        assertEquals("https://demo.example/s?q=%s", (p.meta!!["searchBaseUrl"] as kotlinx.serialization.json.JsonPrimitive).content)
        val list = j("""{"name":"Mine","modules":[{"sourceName":"A","scriptUrl":"https://x.example/a.js"},{"sourceName":"B","scriptUrl":"https://x.example/b.js","nsfw":true},{"nope":1}]}""")
        val r2 = SoraModuleParser.parse(list, "https://x.example/list.json")
        assertEquals("Mine", r2.name)
        assertEquals(listOf("A", "B"), r2.plugins.map { it.name })
        assertTrue("nsfw" in r2.plugins[1].types)
        assertTrue(!SoraModuleParser.accepts(j("""{"pluginLists":[]}""")))
    }

    @Test fun r28_39_soraVideoAnswersMapped() {
        val items = SoraAdapter.itemsOf(j("""[{"title":"One","image":"https://i/1.jpg","href":"https://s/1"},{"title":"Dup","href":"https://s/1"},{"name":"Two","imageURL":"https://i/2.jpg","id":"https://s/2"},{"title":"no link"}]"""))
        assertEquals(listOf("One" to "https://s/1", "Two" to "https://s/2"), items.map { it.title to it.href })
        assertEquals("https://i/2.jpg", items[1].image)
        val d = SoraAdapter.detailsOf(j("""[{"description":"<p>Hi</p> there","aliases":"Alt","airdate":"2020","tags":["A"," ","B"]}]"""))
        assertEquals("Hi there", d.description); assertEquals(listOf("A", "B"), d.tags)
        val eps = SoraAdapter.episodesOf(j("""[{"href":"e2","number":2},{"href":"e1","number":1},{"href":"e1","number":1},{"href":"e3"}]"""))
        assertEquals(listOf("e1", "e2", "e3"), eps.map { it.href })
        assertEquals("an episode without a number takes its place in the list", 4, eps.last().number)
        assertEquals(listOf("https://v/a.m3u8"), SoraAdapter.streamsOf(j("\"https://v/a.m3u8\"")).first.map { it.url })
        val (s, subs) = SoraAdapter.streamsOf(j("""{"streams":[{"title":"HD","streamUrl":"https://v/hd.m3u8","headers":{"Referer":"https://s/"}},{"title":"bad","streamUrl":"javascript:x"}],"subtitles":"https://v/en.vtt"}"""))
        assertEquals(listOf("HD"), s.map { it.title }); assertEquals("https://s/", s[0].headers["Referer"]); assertEquals(listOf("https://v/en.vtt"), subs)
        val flat = SoraAdapter.streamsOf(j("""{"streams":["Sub","https://v/sub.m3u8","Dub","https://v/dub.m3u8"]}""")).first
        assertEquals(listOf("Sub" to "https://v/sub.m3u8", "Dub" to "https://v/dub.m3u8"), flat.map { it.title to it.url })
        assertEquals(listOf("https://v/x.mp4"), SoraAdapter.streamsOf(j("""{"streamUrl":"https://v/x.mp4"}""")).first.map { it.url })
        assertEquals("https://demo.example/s?q=a+b", SoraAdapter.searchUrl(j("""{"searchBaseUrl":"https://demo.example/s?q=%s"}""") as JsonObject, "a b"))
        val best = SoraAdapter.bestMatch(listOf(SoraAdapter.Item("Frieren 2", "2", null), SoraAdapter.Item("Frieren: Beyond Journey's End", "1", null)), "Frieren Beyond Journey's End")
        assertEquals("1", best?.href)
    }

    @Test fun r28_39_soraMangaAndNovelAnswersMapped() {
        val ch = SoraAdapter.mangaChaptersOf(j("""{"en":[["1",[{"id":"c1","title":"Start","chapter":1,"scanlation_group":"G"},{"id":"c1b","chapter":1}]],["2",[{"id":"c2","chapter":2}]]],"fr":[["1",[{"id":"f1","chapter":1}]]]}"""), null)
        assertEquals(listOf("c2", "c1"), ch.map { it.id })
        assertEquals("Start", ch[1].title)
        assertEquals(listOf("f1"), SoraAdapter.mangaChaptersOf(j("""{"en":[["1",[{"id":"c1"}]]],"fr":[["1",[{"id":"f1"}]]]}"""), "FR").map { it.id })
        assertEquals(listOf("https://i/1.jpg", "https://i/2.jpg"), SoraAdapter.imagesOf(j("""["https://i/1.jpg",{"url":"https://i/2.jpg"},"data:x"]""")))
        val nc = SoraAdapter.novelChaptersOf(j("""[{"title":"Ch 1","href":"https://n/1","number":1},{"title":"Ch 2","href":"https://n/2","number":2},{"title":"dup","href":"https://n/2"}]"""))
        assertEquals(listOf("Ch 1", "Ch 2"), nc.map { it.name })
    }

    private val legadoJson = """{
      "bookSourceName":"Demo Books","bookSourceUrl":"https://books.example/#x","bookSourceGroup":"English,Web","bookSourceType":0,
      "searchUrl":"/search?q={{key}}&p={{page}}","exploreUrl":"Hot::/hot/{{page}}\nNew::/new/{{page}}",
      "ruleSearch":{"bookList":"class.book","name":"tag.h3@text","author":"class.author@text","bookUrl":"tag.a.0@href","coverUrl":"tag.img@src"},
      "ruleBookInfo":{"intro":"id.intro@text","tocUrl":"class.toc-link@href"},
      "ruleToc":{"chapterList":"-id.list@tag.li","chapterName":"tag.a@text","chapterUrl":"tag.a@href"},
      "ruleContent":{"content":"id.content@html","replaceRegex":"##Ads here"}
    }"""

    @Test fun r28_39_legadoSourceParsed() {
        val o = j(legadoJson) as JsonObject
        assertTrue(LegadoSource.isBookSource(o))
        val s = LegadoSource.parse(o)!!
        assertEquals("https://books.example", s.url)
        assertEquals(listOf("Hot" to "/hot/{{page}}", "New" to "/new/{{page}}"), s.explore)
        val p = s.plugin("https://repo.example/s.json", o)
        assertEquals(NovelBackends.LEGADO, p.format); assertEquals("English", p.lang)
        // JavaScript in a rule that must run: the source is left out, not listed broken.
        val js = j(legadoJson.replace("\"id.content@html\"", "\"<js>result</js>\"")) as JsonObject
        assertNull(LegadoSource.parse(js))
        val noLinks = j(legadoJson.replace("\"searchUrl\":\"/search?q={{key}}&p={{page}}\",\"exploreUrl\":\"Hot::/hot/{{page}}\\nNew::/new/{{page}}\",", "")) as JsonObject
        assertNull(LegadoSource.parse(noLinks))
        // indexOf: a list of book sources becomes Legado plugins; an LNReader list stays LNReader.
        val idx = NovelSources.indexOf("https://repo.example/s.json", j("[$legadoJson]"))
        assertEquals(listOf("Demo Books"), idx.map { it.name })
        val ln = NovelSources.indexOf("https://repo.example/p.json", j("""[{"id":"demo","name":"Demo","site":"https://d.example","lang":"English","version":"1.0.0","url":"https://repo.example/demo.js","iconUrl":""}]"""))
        assertEquals(listOf("demo"), ln.map { it.id })
        assertTrue(ln.single().format != NovelBackends.LEGADO)
    }

    @Test fun r28_39_legadoRequests() {
        val r = LegadoRules.request("/search?q={{key}}&p={{page}}", "https://b.example", "a b", 2)
        assertEquals("https://b.example/search?q=a+b&p=2", r.url); assertEquals("GET", r.method)
        assertEquals("https://b.example/list/20", LegadoRules.request("/list/{{(page-1)*20}}", "https://b.example", null, 2).url)
        assertEquals("https://b.example/p/b", LegadoRules.request("/p/<a,b,c>", "https://b.example", null, 2).url)
        val post = LegadoRules.request("/s,{\"method\":\"POST\",\"body\":\"kw={{key}}\",\"headers\":{\"X\":\"1\"}}", "https://b.example", "x", 1)
        assertEquals("POST", post.method); assertEquals("kw=x", post.body); assertEquals("1", post.headers["X"])
        assertEquals("https://b.example/s?k=x", LegadoRules.request("/s?k=searchKey", "https://b.example", "x", 1).url)
        try { LegadoRules.request("<js>1</js>", "https://b.example", "x", 1); fail("js link") } catch (_: LegadoUnsupported) {}
        assertEquals(6L, LegadoRules.arithmetic("(1+2)*2"))
    }

    private val page = """<html><body>
      <div class="book"><h3>First</h3><span class="author">Ann</span><a href="/b/1">read</a><a href="/x">x</a><img src="/c/1.jpg"></div>
      <div class="book"><h3>Second</h3><span class="author">Bob</span><a href="/b/2">read</a><img src="/c/2.jpg"></div>
      <ul id="list"><li><a href="/c/1">One</a></li><li><a href="/c/2">Two</a></li></ul>
      <div id="content"><p>Hello</p><script>x()</script><p>Ads here</p></div>
    </body></html>"""

    @Test fun r28_39_legadoRules() {
        val root = LNode.Html(Jsoup.parse(page, "https://b.example/s"))
        val books = LegadoRules.list(root, "class.book")
        assertEquals(2, books.size)
        assertEquals("First", LegadoRules.string(books[0], "tag.h3@text"))
        assertEquals("https://b.example/b/1", LegadoRules.string(books[0], "tag.a.0@href"))
        assertEquals("https://b.example/c/2.jpg", LegadoRules.string(books[1], "tag.img@src"))
        assertEquals("Bob", LegadoRules.string(books[1], "@css:.author@text"))
        assertEquals("Ann", LegadoRules.string(books[0], "//span[@class='author']/text()"))
        assertEquals("Second", LegadoRules.string(books[1], "class.missing@text||tag.h3@text"))
        assertEquals("Second-Bob", LegadoRules.string(books[1], "{{tag.h3@text}}-{{class.author@text}}"))
        val toc = LegadoRules.list(root, "-id.list@tag.li")
        assertEquals(listOf("Two", "One"), toc.map { LegadoRules.string(it, "tag.a@text") })
        val html = LegadoRules.string(root, "id.content@html")!!
        assertTrue(html.contains("Hello")); assertTrue(!html.contains("x()"))
        assertEquals("Hello", LegadoRules.string(root, "id.content@tag.p.0@text"))
        assertEquals("All but first", LegadoRules.replace("Chapter 1 All but first", "Chapter \\d+ ##"))
        assertEquals("12", LegadoRules.replace("id=12&x=3", "id=(\\d+).*##$1###"))
        assertEquals("ab", LegadoRules.replace("aXbX", "X"))
        try { LegadoRules.string(root, "@js:result"); fail("js rule") } catch (_: LegadoUnsupported) {}
    }

    @Test fun r28_39_legadoJsonRules() {
        val root = LegadoRules.nodeOf("""{"data":{"list":[{"name":"A","id":1,"tags":["x","y"]},{"name":"B","id":2}]}}""", "https://b.example")
        val list = LegadoRules.list(root, "$.data.list")
        assertEquals(2, list.size)
        assertEquals("A", LegadoRules.string(list[0], "$.name"))
        assertEquals("/book/2", LegadoRules.string(list[1], "/book/{$.id}"))
        assertEquals("x\ny", LegadoRules.string(list[0], "$.tags"))
        assertEquals(listOf("A", "B"), LegadoRules.list(root, "$..list[*]").map { LegadoRules.string(it, "$.name") })
    }

    @Test fun r28_39_addAnythingKnowsTheNewFormats() {
        assertEquals(UniversalAdd.Kind.SORA_MODULE, UniversalAdd.sniff("https://x/m.json", """{"sourceName":"A","scriptUrl":"a.js"}""".toByteArray()))
        assertEquals(UniversalAdd.Kind.SORA_MODULE, UniversalAdd.sniff("https://x/m.json", """[{"sourceName":"A","scriptUrl":"a.js"}]""".toByteArray()))
        assertEquals(UniversalAdd.Kind.LEGADO_SOURCES, UniversalAdd.sniff("https://x/s.json", legadoJson.toByteArray()))
        assertEquals(UniversalAdd.Kind.LEGADO_SOURCES, UniversalAdd.sniff("https://x/s.json", "[$legadoJson]".toByteArray()))
        assertEquals(UniversalAdd.Kind.LNREADER_REPO, UniversalAdd.sniff("https://x/p.json", """[{"id":"d","name":"D","site":"https://d","lang":"English","version":"1","url":"https://x/d.js"}]""".toByteArray()))
        val sora = UniversalAdd.hint("sora://add?url=https%3A%2F%2Fx.example%2Fm.json")
        assertEquals(UniversalAdd.Kind.SORA_MODULE, sora.kind); assertEquals("https://x.example/m.json", sora.url)
        val legado = UniversalAdd.hint("legado://import/bookSource?src=https://x.example/s.json")
        assertEquals(UniversalAdd.Kind.LEGADO_SOURCES, legado.kind); assertEquals("https://x.example/s.json", legado.url)
        assertEquals("https://x.example/p.json", UniversalAdd.hint("lnreader://repo/add?url=https://x.example/p.json").url)
        assertEquals("https://x.example/r.json", UniversalAdd.hint("anymex://add-repo?url=https://x.example/r.json").url)
        assertEquals("https://x.example/r.json", UniversalAdd.hint("dartotsu://add-repo/https://x.example/r.json").url)
    }
}
