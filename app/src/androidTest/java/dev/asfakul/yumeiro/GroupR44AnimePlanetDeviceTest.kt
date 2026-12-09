/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.tracking.AnimePlanetExport
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import dev.asfakul.yumeiro.ui.screens.settings.TrackingScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.xml.parsers.DocumentBuilderFactory

/** r44 N11 (issue #83): Settings → Tracking has an Anime-Planet card that exports the linked list as MAL XML. */
@RunWith(AndroidJUnit4::class)
class GroupR44AnimePlanetDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = "v:r44ap|https://example.invalid/fma"

    @After fun clean() { MalTrack.unlink(ctx, key) }

    @Test fun cardExportsTheLinkedList() {
        MalTrack.ensureLoaded(ctx)
        MalTrack.link(ctx, key, 5114, false, "R44 Brotherhood")
        MalTrack.progressResult(ctx, key, 5114, false, "R44 Brotherhood", true, null, unit = 12)
        compose.waitUntil(10_000) { MalTrack.links.value[key]?.progress == 12 }
        compose.setContent { MTPlayerTheme { TrackingScreen(onBack = {}) } }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("anime_planet_card", true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("anime_planet_card", true).performScrollTo()
        val animeCount = AnimePlanetExport.linksFor(MalTrack.links.value.values, false).size
        val mangaCount = AnimePlanetExport.linksFor(MalTrack.links.value.values, true).size
        compose.onNodeWithTag("anime_planet_export_anime", true).assertIsEnabled()
        compose.onNodeWithText("Anime ($animeCount)", useUnmergedTree = true).assertExists()
        if (mangaCount == 0) compose.onNodeWithTag("anime_planet_export_manga", true).assertIsNotEnabled()
        compose.onNodeWithTag("anime_planet_open_import", true).assertExists()
        // The bytes the export button writes, parsed as XML on the device.
        val xml = AnimePlanetExport.xml(AnimePlanetExport.linksFor(MalTrack.links.value.values, false), false)
        val d = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
        val ids = d.getElementsByTagName("series_animedb_id")
        val mine = (0 until ids.length).map { ids.item(it) }.first { it.textContent == "5114" }.parentNode.textContent
        Log.i("GR44_AP", "anime=$animeCount manga=$mangaCount entry=${mine.replace('\n', ' ').trim()}")
        assertTrue(mine.contains("12") && mine.contains("Watching"))
        assertEquals("1", d.getElementsByTagName("user_export_type").item(0).textContent)
    }
}
