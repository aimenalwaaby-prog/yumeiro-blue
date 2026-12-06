/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.js.JsSources
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.ui.theme.AccentTone
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r37 item 9: Stremio add-ons, JavaScript sources, script (Vega) plugins and Tachiyomi / Aniyomi extensions and
 * repos are shared by every profile again (F-19-EXT-2 had made a later profile start empty). Removing in one
 * profile removes for all. A profile switch restarts the app, modelled by each store's resetForTests().
 * Old code: a profile made later starts empty.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileEcosystemsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var server: MockWebServer

    private fun clean() {
        listOf("stremio", "js", "scripts", "tachiyomi").forEach { File(ctx.filesDir, it).deleteRecursively() }
        StremioAddons.resetForTests(); JsSources.resetForTests(); EcosystemRegistry.resetForTests()
        ProfileScope.resetForTests(ctx); Profiles.resetForTests(ctx)
    }

    @Before fun setUp() {
        clean()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val id = request.url.encodedPath.trim('/').substringBefore('/')
                return MockResponse.Builder().body("""{"id":"$id","name":"Addon $id","version":"1.0.0","types":["movie"],"resources":["stream"],"catalogs":[]}""").build()
            }
        }
        server.start()
    }
    @After fun tearDown() { server.close(); clean() }

    private fun waitUntil(ms: Long = 5000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < end) Thread.sleep(20)
    }

    /** A profile switch: the app restarts, every store loads again. */
    private fun restartAs(id: String) {
        Profiles.select(ctx, id)
        StremioAddons.resetForTests(); JsSources.resetForTests(); EcosystemRegistry.resetForTests()
        ProfileScope.resetMemoryForTests()
    }

    // region Stremio
    private val addonsFile get() = File(File(ctx.filesDir, "stremio").apply { mkdirs() }, "addons.json")
    private fun savedAddons() = JSONArray(addonsFile.readText()).let { a -> List(a.length()) { a.getString(it) }.sorted() }
    private fun startStremio(expect: Int): List<String> {
        StremioAddons.start(ctx)
        waitUntil { StremioAddons.addons.value.size >= expect }
        Thread.sleep(300) // nothing else may arrive
        return StremioAddons.addons.value.map { it.manifestUrl }.sorted()
    }

    @Test fun stremioAddonsAreShared() {
        val a = server.url("/a/manifest.json").toString(); val b = server.url("/b/manifest.json").toString()
        addonsFile.writeText(JSONArray(listOf(a, b)).toString())
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf(a, b), startStremio(2))
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id)
        assertEquals("a profile made later sees every add-on", listOf(a, b), startStremio(2))
        val c = server.url("/c/manifest.json").toString()
        runBlocking { StremioAddons.add(ctx, c).getOrThrow() }
        restartAs(Profiles.DEFAULT)
        assertTrue("the parent gets the guest's add-on", c in startStremio(3))
        StremioAddons.remove(ctx, b)
        assertEquals(listOf(a, c).sorted(), savedAddons())
    }
    // endregion

    // region JavaScript
    private val jsDir get() = File(ctx.filesDir, "js").apply { mkdirs() }
    private fun jsEntry(id: String) = """{"id":"$id","name":"S$id","sourceCodeLanguage":"1","itemType":"1","sourceCodeUrl":"https://x.example/$id.js"}"""
    private fun loadJs() { JsSources.start(ctx); runBlocking { JsSources.repairMissing(ctx) } }
    private fun jsIds() = JsSources.state.value.installed.map { it.id }.sorted()

    @Test fun javascriptSourcesAndReposAreShared() {
        File(jsDir, "repos.json").writeText("""["https://r.example/index.json"]""")
        File(jsDir, "sources.json").writeText("[${jsEntry("1")},${jsEntry("2")}]")
        listOf("1", "2").forEach { File(jsDir, "$it.js").writeText("class DefaultExtension {}") }
        restartAs(Profiles.DEFAULT); loadJs()
        assertEquals(listOf("1", "2"), jsIds())
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id); loadJs()
        assertEquals("a profile made later sees every source", listOf("1", "2"), jsIds())
        assertEquals(listOf("https://r.example/index.json"), JsSources.state.value.repos)
        JsSources.uninstall(ctx, "2")
        assertFalse("one shared list: code deleted", File(jsDir, "2.js").isFile)
        restartAs(Profiles.DEFAULT); loadJs()
        assertEquals(listOf("1"), jsIds())
    }
    // endregion

    // region Script plugins (Vega)
    private fun plugin(id: String) = EcosystemRegistry.Installed("http://127.0.0.1:1/r.json", SourceHub.Ecosystem.VEGA, id, "P$id", "1", null, emptyMap())
    private fun loadScripts(): List<String> = runBlocking { EcosystemRegistry.available(ctx); EcosystemRegistry.state.value.installed.map { it.id }.sorted() }

    @Test fun scriptPluginsAreShared() {
        val p1 = plugin("one"); val p2 = plugin("two")
        File(ctx.filesDir, "scripts").mkdirs()
        File(File(ctx.filesDir, "scripts"), "registry.json").writeText(EcosystemRegistry.encode(EcosystemRegistry.State(emptyList(), listOf(p1, p2))).toString())
        listOf(p1, p2).forEach { File(EcosystemRegistry.dirOf(ctx, it).apply { mkdirs() }, "index.js").writeText("x") }
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("one", "two"), loadScripts())
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id)
        assertEquals("a profile made later sees every plugin", listOf("one", "two"), loadScripts())
        EcosystemRegistry.uninstall(ctx, p2.key)
        assertFalse("one shared list: code deleted", EcosystemRegistry.dirOf(ctx, p2).isDirectory)
    }
    // endregion

    // region Tachiyomi / Aniyomi
    private val tachiDir get() = File(ctx.filesDir, "tachiyomi").apply { mkdirs() }
    private fun tachi(): Pair<List<String>, List<String>> = runBlocking {
        TachiyomiExtensions.reload(ctx)
        TachiyomiExtensions.state.value.let { s -> s.installed.map { it.pkg }.sorted() to s.repos.map { it.url }.sorted() }
    }

    @Test fun tachiyomiExtensionsAndReposAreShared() {
        File(tachiDir, "repos.json").writeText("""[{"url":"https://repo.example","kind":"ANIME","name":"R"}]""")
        val anime = File(tachiDir, "anime").apply { mkdirs() }
        listOf("pkg.one", "pkg.two").forEach { File(anime, "$it.ext").writeText("not an apk") }
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("pkg.one", "pkg.two") to listOf("https://repo.example"), tachi())
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id)
        assertEquals("a profile made later sees every extension", listOf("pkg.one", "pkg.two") to listOf("https://repo.example"), tachi())
        runBlocking { TachiyomiExtensions.uninstall(ctx, "pkg.two") }
        assertFalse("one shared list: file deleted", File(anime, "pkg.two.ext").isFile)
    }
    // endregion
}
