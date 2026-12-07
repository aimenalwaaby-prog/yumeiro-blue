package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.sources.SourceMarket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r37 items 2-3: Discover lists script (SkyStream, Nuvio, Vega, Zangetsu, Hikari, Sora) and novel (LNReader, Legado) repos. */
class DiscoveryKindsTest {
    private val json = """
        {"version":1,"generated":"2026-12-06T00:00:00Z",
         "scripts":[{"url":"https://raw.githubusercontent.com/a/vega/main/manifest.json","github":"a/vega","name":"vega","owner":"a","stars":40,"count":43,"format":"vega","score":9},
                    {"url":"https://raw.githubusercontent.com/b/nv/main/manifest.json","github":"b/nv","name":"nv","owner":"b","stars":5,"count":29,"format":"nuvio","score":3}],
         "novels":[{"url":"https://raw.githubusercontent.com/l/p/main/plugins.min.json","github":"l/p","name":"p","owner":"l","stars":900,"count":375,"format":"lnreader","score":40}],
         "aniyomi":[],"mihon":[],"mangayomi":[],"stremio":[]}
    """.trimIndent()

    @Test fun scriptAndNovelReposAreRead() {
        val c = SourceMarket.parse(json)
        assertEquals(listOf("vega", "nuvio"), c.repos[SourceMarket.Kind.SCRIPTS]!!.map { it.format })
        assertEquals("lnreader", c.repos[SourceMarket.Kind.NOVELS]!!.single().format)
        assertEquals(listOf("nuvio", "vega"), SourceMarket.formatsOf(c.repos[SourceMarket.Kind.SCRIPTS]!!))
        assertEquals("SkyStream", SourceMarket.formatLabel("skystream"))
        assertEquals("LNReader", SourceMarket.formatLabel("lnreader"))
    }

    @Test fun searchingAFormatNameFindsItsRepos() {
        val list = SourceMarket.parse(json).repos[SourceMarket.Kind.SCRIPTS]!!
        assertEquals(listOf("nv"), SourceMarket.filterRepos(list, "Nuvio", SourceMarket.Sort.TOP, false).map { it.name })
    }

    @Test fun scriptAndNovelPagesShowDiscover() {
        val main = File("src/main/java/dev/asfakul/yumeiro/ui/screens")
        assertTrue(File(main, "sources/ScriptReposTab.kt").readText().contains("SourceMarket.Kind.SCRIPTS"))
        assertTrue(File(main, "novel/NovelScreens.kt").readText().contains("SourceMarket.Kind.NOVELS"))
    }
}
