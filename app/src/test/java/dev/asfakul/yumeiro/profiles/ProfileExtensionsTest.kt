/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.profiles

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.InstalledExtension
import dev.asfakul.yumeiro.ui.theme.AccentTone
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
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
 * r37 item 9: profiles made after the first one only saw the few extensions they installed themselves (F-19-EXT
 * ownership), so "Show videos from" listed about five sources there. Every profile now sees every installed
 * extension and repository; removing one removes it for all (one shared list). A profile switch restarts the app,
 * modelled here by ExtensionManager.resetForTests() + ensureLoaded().
 * Old code: the new profile sees no extensions and the parent does not see the guest's repository.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileExtensionsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val dir get() = File(ctx.filesDir, "extensions")
    private lateinit var server: MockWebServer

    private fun ext(name: String) = InstalledExtension(
        internalName = name, name = name, version = 1, repoUrl = "https://r.example/repo.json", repoName = "R",
        fileName = "$name.cs3", sourceUrl = "https://r.example/$name.cs3", sha256 = "0", enabled = false,
    )

    private fun writeState(vararg list: InstalledExtension) {
        dir.mkdirs()
        list.forEach { File(dir, "plugins").mkdirs(); File(File(dir, "plugins"), it.fileName).writeText("x") }
        File(dir, "state.json").writeText(JSONObject().put("version", 1).put("installed", JSONArray().apply { list.forEach { put(it.toJson()) } })
            .put("repos", JSONArray()).put("removedDefaults", JSONArray()).toString())
    }

    private fun restartAs(id: String) = runBlocking {
        Profiles.select(ctx, id)
        ExtensionManager.resetForTests(); ProfileScope.resetMemoryForTests()
        ExtensionManager.ensureLoaded(ctx)
    }
    private fun names() = ExtensionManager.state.value.installed.map { it.name }.sorted()
    private fun onDisk(): List<String> = JSONObject(File(dir, "state.json").readText()).getJSONArray("installed").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }.sorted()

    @Before fun setUp() {
        dir.deleteRecursively(); Profiles.resetForTests(ctx); ProfileScope.resetForTests(ctx); ExtensionManager.resetForTests()
        server = MockWebServer(); server.start()
    }
    @After fun tearDown() { server.close(); ExtensionManager.resetForTests(); ProfileScope.resetForTests(ctx); Profiles.resetForTests(ctx) }

    @Test fun tableRules() {
        val t = ProfileScope.Table().seeded(listOf("a"), listOf("0", "1"))
        assertTrue(t.visible("a", "0") && t.visible("a", "1"))
        assertTrue("no record = everyone (restored backup)", t.visible("restored", "1"))
        val c = t.claim("b", "1")
        assertFalse(c.visible("b", "0")); assertTrue(c.visible("b", "1"))
        val r = c.release("a", "1", listOf("0", "1"))
        assertFalse(r.visible("a", "1")); assertTrue(r.keptByOthers("a"))
        assertFalse(c.release("b", "1", listOf("0", "1")).keptByOthers("b"))
        assertTrue(c.dropProfile("1").orphan("b"))
        assertEquals(c, ProfileScope.Table.fromJson(c.toJson()))
        assertEquals("seeding runs once", t, t.seeded(listOf("x"), listOf("9")))
    }

    @Test fun everyProfileSeesEveryExtensionAndRemovingIsShared() {
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        writeState(ext("Alpha"), ext("Beta"))
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("Alpha", "Beta"), names())
        restartAs(kid.id)
        assertEquals(listOf("Alpha", "Beta"), names())
        runBlocking { ExtensionManager.uninstall(ctx, ext("Beta").key) }
        assertEquals(listOf("Alpha"), onDisk())
        assertFalse("one shared list: the file is gone", File(File(dir, "plugins"), "Beta.cs3").isFile)
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("Alpha"), names())
    }

    @Test fun aProfileMadeLaterSeesEverythingAndItsRepositoryIsShared() {
        writeState(ext("Alpha"), ext("Beta"), ext("Gamma"), ext("Delta"), ext("Eps"), ext("Zeta"), ext("Eta"))
        restartAs(Profiles.DEFAULT)
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id)
        assertEquals("made later: still every extension (not five, not none)", 7, names().size)
        server.enqueue(MockResponse.Builder().body("""{"name":"Guest repo","pluginLists":["plugins.json"]}""").build())
        val url = server.url("/repo.json").toString()
        runBlocking { ExtensionManager.addRepository(ctx, url) }
        restartAs(Profiles.DEFAULT)
        assertEquals(7, names().size)
        assertEquals("the parent sees the repository the guest added", listOf("Guest repo"), ExtensionManager.state.value.repos.map { it.name })
        assertTrue(Profiles.remove(ctx, guest.id))
        restartAs(Profiles.DEFAULT)
        assertEquals("removing a profile keeps the shared sources", 7, names().size)
        assertEquals(listOf("Guest repo"), ExtensionManager.state.value.repos.map { it.name })
    }
}
