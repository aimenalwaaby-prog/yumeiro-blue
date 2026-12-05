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
 * R35 item 7 (cinefreak.net's vidzer player): the framed player fetches an MKV with no Range, no extension and no
 * telling type, then feeds it to MediaSource (the `<video>` shows only a blob:). Old code: nothing was offered.
 * New: the page tap sees the Matroska header in the first chunk and offers the file with the frame as Referer.
 */
@RunWith(AndroidJUnit4::class)
class GroupR35CinefreakDeviceTest {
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
  fetch('/s/tkt-9aYG?e=1700000000').then(function (r) { return r.arrayBuffer(); }).then(function (b) { document.body.setAttribute('data-got', b.byteLength); });
</script></body></html>
""".trimIndent()

    private fun mkvHead(): ByteArray = ByteArray(65536).also { b -> byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()).copyInto(b) }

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
                        MockResponse.Builder().addHeader("Content-Type", "application/octet-stream")
                            .body(Buffer().write(mkvHead())).build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        siteUrl = server.url("/movie/1").toString()
        inst.runOnMainSync { WebsiteTab.close(); SavedSites.init(ctx); SavedSites.add(ctx, siteUrl, "YuCineSite") }
        IncomingMedia.consume()
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.close(); SavedSites.sites.value.filter { it.name == "YuCineSite" }.forEach { SavedSites.remove(ctx, it.url) } }
        IncomingMedia.consume()
        runCatching { server.close() }
    }

    @Test fun mseFileFetchIsOfferedAsTheStream() {
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen(onBack = {}) } } }
        assertTrue("no site row", waitFor(15_000) { hasText("YuCineSite") })
        compose.onAllNodesWithText("YuCineSite", substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the MSE player's MKV was never offered (old code); requests=$paths", waitFor(30_000) { hasText("/s/tkt-9aYG") })
        assertTrue("more than the one stream offered", count("page_finder_stream") == 1)
        Log.i("YuCine", "requests=$paths")
    }
}
