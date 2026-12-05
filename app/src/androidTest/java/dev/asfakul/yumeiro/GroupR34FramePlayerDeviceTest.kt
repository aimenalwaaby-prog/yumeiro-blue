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
 * r34 item 6 (cinefreak.net pattern): the page's player lives in a frame and fetches the whole MP4 from a ticket
 * address with no extension, asking for a byte range; no `<video src>`, no playlist. Old code: nothing was offered.
 * New: the range request is probed (first 2 KB) and offered as the stream.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34FramePlayerDeviceTest {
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
<!doctype html><html><head><title>Frame Movie</title></head><body style="background:#000;color:#fff">
<h1>Frame Movie</h1><iframe src="/player/embed" width="320" height="180"></iframe>
</body></html>
""".trimIndent()
    // The framed player reads the file through fetch with a range (as MSE players do), never naming it in the DOM.
    private val frame = """
<!doctype html><html><body><script>
  fetch('/s/tkt-9aYG?e=1700000000', { headers: { 'Range': 'bytes=0-65535' } }).then(function (r) { return r.arrayBuffer(); }).then(function (b) { document.body.setAttribute('data-got', b.byteLength); });
</script></body></html>
""".trimIndent()

    private fun mp4Head(): ByteArray = ByteArray(4096).also { b -> "\u0000\u0000\u0000\u0018ftypisom".toByteArray(Charsets.ISO_8859_1).copyInto(b) }

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += path + " range=" + request.headers["Range"]
                return when {
                    path == "/movie/1" -> MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(page).build()
                    path == "/player/embed" -> MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(frame).build()
                    path.startsWith("/s/") -> {
                        val body = mp4Head()
                        MockResponse.Builder().code(206).addHeader("Content-Type", "application/octet-stream")
                            .addHeader("Content-Range", "bytes 0-${body.size - 1}/734003200").addHeader("Accept-Ranges", "bytes")
                            .body(Buffer().write(body)).build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        siteUrl = server.url("/movie/1").toString()
        inst.runOnMainSync { WebsiteTab.close(); SavedSites.init(ctx); SavedSites.add(ctx, siteUrl, "YuFrameSite") }
        IncomingMedia.consume()
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.close(); SavedSites.sites.value.filter { it.name == "YuFrameSite" }.forEach { SavedSites.remove(ctx, it.url) } }
        IncomingMedia.consume()
        runCatching { server.close() }
    }

    @Test fun framedPlayersRangeFetchIsOfferedAsTheStream() {
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen(onBack = {}) } } }
        assertTrue("no site row", waitFor(15_000) { hasText("YuFrameSite") })
        compose.onAllNodesWithText("YuFrameSite", substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the framed player's file was never offered (old code); requests=$paths", waitFor(30_000) { hasText("/s/tkt-9aYG") })
        assertTrue("more than the one stream offered", count("page_finder_stream") == 1)
        Log.i("YuFrame", "requests=$paths")
        assertTrue("the probe did not read only the first bytes", paths.any { it.startsWith("/s/") && it.endsWith("range=bytes=0-2047") })
    }
}
