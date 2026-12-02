/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.Context
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Item
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Kind
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.ui.screens.downloads.OfflineTitleScreen
import dev.asfakul.yumeiro.ui.screens.downloads.offlineEpisodes
import dev.asfakul.yumeiro.ui.screens.library.LibraryShelves
import dev.asfakul.yumeiro.ui.screens.library.libraryShelves
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Issue #62 "mix downloads and Library in one" (and #61): downloads show in the Library as their own shelf, grouped
 * per title; a tap opens an offline title page with the title page's details (saved on the phone) and its
 * downloaded episodes. The private vault never shows there. Old code: no Downloaded shelf, no OfflineMeta, no
 * offline title page (this test does not compile on it).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Issue62OfflineLibraryTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    private fun ep(id: String, title: String, url: String, order: Int, at: Long, status: Status = Status.DONE, hidden: Boolean = false, api: String = "Hikari") = Item(
        id, title, api, url, "Episode $order", "https://img.example.org/$id.jpg", emptyMap(), "https://cdn.example.org/$id.mp4", false, emptyMap(), "$id.mp4",
        status = status, bytes = 4, total = 4, kind = Kind.EPISODE, folder = "$title ($api)", order = order, finishedAt = at, hidden = hidden, data = "ep$id", createdAt = 0,
    )

    private fun detail() = OnlineDetail(
        api = "Hikari", url = "https://site.example/frieren", name = "Frieren", kind = OnlineKind.ANIME, type = "Anime",
        posterUrl = "https://img.example.org/p.jpg", backgroundUrl = "https://img.example.org/b.jpg", posterHeaders = emptyMap(),
        plot = "An elf mage walks on after the hero's journey.", year = 2023, tags = listOf("Adventure", "Fantasy"), durationMin = 24,
        score = 9.1, contentRating = "PG-13", playData = null, episodes = emptyMap(), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    // Put the real (offline) Robolectric state back: later tests in the same JVM read it (AppNavigationCrashTest).
    @After fun tearDown() {
        OnlineDownloads.unloadForTests()
        dev.asfakul.yumeiro.network.Connectivity.overrideForTests(dev.asfakul.yumeiro.network.Connectivity.isOnline(ctx))
    }

    @Test fun a_shelfGroupsFinishedEpisodesPerTitleNewestFirst() {
        val items = listOf(
            ep("1", "Frieren", "https://site.example/frieren", 1, at = 100),
            ep("2", "Frieren", "https://site.example/frieren", 2, at = 300),
            ep("3", "Dandadan", "https://site.example/dandadan", 1, at = 200),
            ep("4", "Dandadan", "https://site.example/dandadan", 2, at = 0, status = Status.RUNNING),
            ep("5", "Secret", "https://site.example/secret", 1, at = 900, hidden = true),
        )
        val shelf = LibraryShelves.downloaded(items)
        assertEquals(listOf("Frieren", "Dandadan"), shelf.map { it.title })
        assertEquals(listOf(2, 1), shelf.map { it.episodes })
        assertFalse("a vault (private) download is on the Library shelf", shelf.any { it.title == "Secret" })
        val many = (1..20).map { ep("m$it", "T$it", "https://site.example/t$it", 1, at = it.toLong()) }
        assertEquals(LibraryShelves.MAX, LibraryShelves.downloaded(many).size)
        assertEquals(20, LibraryShelves.downloadedAll(many).size)
    }

    @Test fun b_metaRoundTripsAndKeysAreStable() {
        val m = OfflineMeta.fromDetail(detail(), now = 42)
        val back = OfflineMeta.fromJson(OfflineMeta.toJson(m))
        assertEquals(m, back)
        assertEquals(OfflineMeta.key("Hikari", "https://site.example/frieren"), OfflineMeta.key("Hikari", "https://site.example/frieren"))
        assertTrue(OfflineMeta.key("Hikari", "a") != OfflineMeta.key("Other", "a"))
        assertNull(OfflineMeta.fromJson("not json"))
        val sparse = OfflineMeta.fromJson("""{"api":"A","titleUrl":"u","name":"N"}""")!!
        assertNull(sparse.plot); assertNull(sparse.year); assertTrue(sparse.tags.isEmpty())
    }

    @Test fun c_offlinePageEpisodesAreTheTitlesOwnInOrderWithoutTheVault() {
        val items = listOf(
            ep("2", "Frieren", "https://site.example/frieren", 2, at = 300),
            ep("1", "Frieren", "https://site.example/frieren", 1, at = 100),
            ep("x", "Frieren", "https://site.example/frieren", 3, at = 50, hidden = true),
            ep("o", "Other", "https://site.example/other", 1, at = 1),
        )
        assertEquals(listOf("1", "2"), offlineEpisodes(items, "Hikari", "https://site.example/frieren").map { it.id })
    }

    @Test fun d_detailsAreSavedAndGoWithTheLastDownload() {
        val d = detail()
        val dir = File(ctx.filesDir, "offline_meta").apply { mkdirs() }
        File(dir, OfflineMeta.key(d.api, d.url) + ".json").writeText(OfflineMeta.toJson(OfflineMeta.fromDetail(d)))
        assertNotNull(OfflineMeta.get(ctx, d.api, d.url))
        val left = listOf(ep("2", "Frieren", d.url, 2, at = 2))
        assertFalse("details would go while a download is left", OfflineMeta.orphaned(left, d.api, d.url))
        assertFalse("a vault download keeps the details", OfflineMeta.orphaned(listOf(ep("v", "Frieren", d.url, 3, at = 3, hidden = true)), d.api, d.url))
        assertTrue(OfflineMeta.orphaned(emptyList(), d.api, d.url))
        OfflineMeta.forget(ctx, d.api, d.url)
        assertNull("details kept after the last download was deleted", OfflineMeta.get(ctx, d.api, d.url))
        val src = File("src/main/java/dev/asfakul/yumeiro/online/download/OnlineDownloads.kt").readText()
        assertTrue("delete() does not drop the details with the last download", src.contains("OfflineMeta.orphaned(_all.value, item.api, item.titleUrl)"))
    }

    @Test fun e_libraryShowsTheDownloadedShelfAndOpensTheTitle() {
        val shelf = LibraryShelves.downloaded(listOf(ep("1", "Frieren", "https://site.example/frieren", 1, at = 1)))
        var opened: LibraryShelves.Downloaded? = null
        var seeAll = false
        rule.setContent {
            MTPlayerTheme {
                LazyColumn {
                    libraryShelves(
                        emptyList(), emptyList(), 0, 0, onOpenTitle = {}, onOpenBook = {}, onSeeMyList = {}, onSeeReading = {},
                        downloaded = shelf, downloadedCount = shelf.size, onOpenDownloaded = { opened = it }, onSeeDownloads = { seeAll = true },
                    )
                }
            }
        }
        rule.onNodeWithTag("lib_shelf_downloaded").assertIsDisplayed()
        rule.onNodeWithText("1 downloaded").assertIsDisplayed()
        rule.onNodeWithTag("lib_shelf_dl").performClick()
        assertEquals("Frieren", opened?.title)
        rule.onNodeWithTag("lib_shelf_downloaded_all").performClick()
        assertTrue(seeAll)
    }

    @Test fun f_offlinePageShowsSavedDetailsAndEpisodesWithNoInternet() {
        dev.asfakul.yumeiro.network.Connectivity.overrideForTests(false)
        val d = detail()
        val dir = File(ctx.filesDir, "offline_meta").apply { mkdirs() }
        File(dir, OfflineMeta.key(d.api, d.url) + ".json").writeText(OfflineMeta.toJson(OfflineMeta.fromDetail(d)))
        OnlineDownloads.setItemsForTest(ctx, listOf(
            ep("1", "Frieren", d.url, 1, at = 1), ep("2", "Frieren", d.url, 2, at = 2), ep("v", "Frieren", d.url, 3, at = 3, hidden = true),
        ))
        var online: OnlineItem? = null
        rule.setContent {
            MTPlayerTheme { OfflineTitleScreen(d.api, d.url, "Frieren", onBack = {}, onPlayVideo = {}, onOpenOnline = { online = it }) }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("offline_plot").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("offline_name").assertIsDisplayed()
        rule.onNodeWithText("An elf mage walks on after the hero's journey.").assertIsDisplayed()
        rule.onNodeWithTag("offline_facts").assertIsDisplayed()
        rule.onNodeWithText("2 downloaded").assertIsDisplayed()
        assertEquals("the vault episode shows on the offline page", 2, rule.onAllNodesWithTag("library_download").fetchSemanticsNodes().size)
        rule.onNodeWithTag("offline_open_online").performClick()
        assertEquals(d.url, online?.url); assertEquals(d.api, online?.api)
    }
}
