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
 * r41 item 57: each profile has its own extensions and repositories (r37 item 9 had made them one shared list, so
 * Profile 1's extensions showed in Profile 2). Extensions installed while sharing was on (no ownership record)
 * belong to the main profile after the update. The file stays shared: removing it in one profile keeps it for a
 * profile that still has it. A profile switch restarts the app, modelled by ExtensionManager.resetForTests() +
 * ensureLoaded().
 * Old code (scoping off): the second profile sees the main profile's extensions and the guest's repository leaks.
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
        // r41 item 57: keys with no record go to the main profile once; recorded owners stay.
        val o = c.owned(listOf("a", "b", "old"), "0")
        assertTrue(o.visible("old", "0")); assertFalse("installed while shared: main profile only", o.visible("old", "1"))
        assertTrue("a recorded owner keeps it", o.visible("b", "1") && o.visible("a", "1"))
        assertEquals("runs once", o, o.owned(listOf("later"), "0"))
        assertEquals(o, ProfileScope.Table.fromJson(o.toJson()))
    }

    @Test fun eachProfileHasItsOwnExtensions() {
        assertTrue(ProfileScope.enabled())
        val kid = Profiles.add(ctx, "Kid", AccentTone.SAKURA)
        writeState(ext("Alpha"), ext("Beta"))
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("Alpha", "Beta"), names())
        restartAs(kid.id)
        assertEquals("the main profile's extensions are not the kid's", emptyList<String>(), names())
        // The kid installs Beta too (same shared file).
        ProfileScope.claim(ctx, ProfileScope.EXTENSIONS, ext("Beta").key)
        restartAs(kid.id)
        assertEquals(listOf("Beta"), names())
        runBlocking { ExtensionManager.uninstall(ctx, ext("Beta").key) }
        assertTrue("the main profile still has it: the file stays", File(File(dir, "plugins"), "Beta.cs3").isFile)
        restartAs(kid.id)
        assertEquals(emptyList<String>(), names())
        restartAs(Profiles.DEFAULT)
        assertEquals(listOf("Alpha", "Beta"), names())
    }

    @Test fun aGuestsRepositoryIsItsOwn() {
        writeState(ext("Alpha"), ext("Beta"), ext("Gamma"))
        restartAs(Profiles.DEFAULT)
        val guest = Profiles.add(ctx, "Guest", AccentTone.MATCHA)
        restartAs(guest.id)
        assertEquals(0, names().size)
        server.enqueue(MockResponse.Builder().body("""{"name":"Guest repo","pluginLists":["plugins.json"]}""").build())
        val url = server.url("/repo.json").toString()
        runBlocking { ExtensionManager.addRepository(ctx, url) }
        assertEquals(listOf("Guest repo"), ExtensionManager.state.value.repos.map { it.name })
        restartAs(Profiles.DEFAULT)
        assertEquals(3, names().size)
        assertEquals("the parent does not get the guest's repository", emptyList<String>(), ExtensionManager.state.value.repos.map { it.name })
        assertTrue(Profiles.remove(ctx, guest.id))
        restartAs(Profiles.DEFAULT)
        assertEquals("removing a profile keeps the main profile's sources", 3, names().size)
        assertEquals("and drops what only it had", emptyList<String>(), ExtensionManager.state.value.repos.map { it.name })
    }
}
