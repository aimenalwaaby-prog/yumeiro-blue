/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r34 item 35 (hamyra.xyz pattern, recorded 5 Dec 2026): the page's `<video>` plays an HLS master from an address with
 * no extension (`/px/hls?t=<token>`, served as application/vnd.apple.mpegurl). Old code offered it as a plain video
 * file, so the player got the wrong format. New: the source is read once and offered as an HLS stream.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34HamyraDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private lateinit var siteUrl: String
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private fun hasText(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun count(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun waitFor(ms: Long, what: () -> Boolean) = runCatching { compose.waitUntil(ms) { what() }; true }.getOrDefault(false)

    private val page = """
<!doctype html><html><head><title>Hamyra Pattern Movie</title></head><body style="background:#000;color:#fff">
<h1>Movie</h1><video id="v" muted playsinline width="320" height="180"></video>
<script>document.getElementById('v').src = '/px/hls?t=TEST_TOKEN_k-gcn';</script>
</body></html>
""".trimIndent()
    private val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720\nhls.m3u8?t=TEST_720\n"
    private val media = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg?t=1\n#EXT-X-ENDLIST\n"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += path + " range=" + request.headers["Range"]
                val hls = "application/vnd.apple.mpegurl"
                return when (path) {
                    "/movie/550" -> MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(page).build()
                    "/px/hls" -> MockResponse.Builder().addHeader("Content-Type", hls).body(master).build()
                    "/px/hls.m3u8" -> MockResponse.Builder().addHeader("Content-Type", hls).body(media).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        siteUrl = server.url("/movie/550").toString()
        inst.runOnMainSync { WebsiteTab.close(); SavedSites.init(ctx); SavedSites.add(ctx, siteUrl, "YuHamyraSite") }
        IncomingMedia.consume()
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.close(); SavedSites.sites.value.filter { it.name == "YuHamyraSite" }.forEach { SavedSites.remove(ctx, it.url) } }
        IncomingMedia.consume()
        runCatching { server.close() }
    }

    @Test fun extensionlessVideoSourceIsOfferedAsHls() {
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen(onBack = {}) } } }
        assertTrue("no site row", waitFor(15_000) { hasText("YuHamyraSite") })
        compose.onAllNodesWithText("YuHamyraSite", substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the video's source was never offered; requests=$paths", waitFor(30_000) { hasText("/px/hls?t=TEST_TOKEN") })
        assertTrue("offered as a plain file, not HLS (old code); requests=$paths", waitFor(15_000) { hasText("HLS stream") })
        Log.i("YuHamyra", "requests=$paths streams=${count("page_finder_stream")}")
        assertTrue("variant playlists offered next to the master", count("page_finder_stream") == 1)
    }
}
