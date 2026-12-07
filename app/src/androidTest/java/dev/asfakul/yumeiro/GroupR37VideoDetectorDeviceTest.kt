/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import android.webkit.WebView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.web.BrowserFilters
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * r37 item 29 (the website video detector found nothing on hamyra.xyz and cinefreak.net), on a real WebView with a
 * local server as two sites (localhost = the site, 127.0.0.1 = the ad network), ad filter on:
 *  ad_gate     hamyra.xyz-style "watch an ad to unlock": the site's button opens an ad window and unlocks the
 *              player when the visitor comes back. The page must unlock, no ad may load, and the detector must
 *              find the player's extensionless playlist (`/px/hls?t=`).
 *  plain_ua    cinefreak.net-style player that holds the video back from embedded WebViews (`; wv`): the browser
 *              presents itself without the markers, the player loads its MKV and the detector finds it.
 * Log tag YuR37Det; `GR37_DET <check> PASS|FAIL` per check.
 */
@RunWith(AndroidJUnit4::class)
class GroupR37VideoDetectorDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private fun log(s: String) = Log.i("YuR37Det", s)
    private fun has(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(ms: Long, what: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(what).getOrDefault(false) }; true }.getOrDefault(false)
    private val local get() = server.url("/").toString().trimEnd('/')
    private val other get() = local.replace("localhost", "127.0.0.1")
    private fun asked(p: String) = synchronized(paths) { paths.any { it == p } }
    private val failed = ArrayList<String>()
    private fun check(name: String, ok: Boolean, detail: String = "") {
        log("GR37_DET $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) { failed += name; FirstRun.shot("gr37det_fail_$name") }
    }

    private fun html(title: String, body: String) = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>$title</title></head>" +
        "<body style=\"margin:0;background:#111;color:#eee;font:16px sans-serif\">$body</body></html>"
    private val big = "display:block;width:90vw;height:22vh;background:#244;color:#fff;font-size:22px;margin:8px;border:0"
    private val playlist = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXTINF:4.0,\nseg1.ts\n#EXT-X-ENDLIST\n"
    /** An EBML (Matroska) header followed by padding: what the detector's probe reads first. */
    private val mkv: ByteArray = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte(), 0x01,
        0x42, 0xF7.toByte(), 0x81.toByte(), 0x01, 0x42, 0x82.toByte(), 0x88.toByte()) + "matroska".toByteArray() + ByteArray(4096)

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += "${request.url.host}$path"
                fun page(b: String) = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(b).build()
                return when (path) {
                    // hamyra.xyz: Unlock → an ad window; the player unlocks when the visitor is back.
                    "/gate" -> page(html("Yu Gate",
                        "<button id=\"unlock\" style=\"$big\" onclick=\"var w=window.open('$other/adpop');if(!w){document.title='Yu Locked';return;}" +
                            "document.title='Yu Waiting';document.addEventListener('visibilitychange',function(){if(document.visibilityState==='visible'&&document.title!=='Yu Unlocked'){" +
                            "var v=document.createElement('video');v.muted=true;v.autoplay=true;v.src='$local/px/hls?t=abc';document.body.appendChild(v);document.title='Yu Unlocked';}});\">Watch ad to unlock</button>"))
                    "/px/hls" -> MockResponse.Builder().addHeader("Content-Type", "application/vnd.apple.mpegurl").body(playlist).build()
                    "/px/seg1.ts" -> MockResponse.Builder().addHeader("Content-Type", "video/mp2t").body(Buffer().write(ByteArray(188 * 8) { if (it % 188 == 0) 0x47 else 0 })).build()
                    "/adpop" -> page(html("Yu Ad", "<h1>AD</h1>"))
                    // cinefreak.net: the player (in a frame) refuses embedded WebViews.
                    "/cine" -> page(html("Yu Cine", "<iframe id=\"player\" src=\"$local/player\" style=\"$big\" allow=\"autoplay\"></iframe>"))
                    "/player" -> page(html("Yu Player", "<script>if(/; wv\\)|Version\\/4\\.0/.test(navigator.userAgent)){document.write('<p>refused</p>');}" +
                        "else{document.write('<video id=\"v\" muted autoplay src=\"$local/film.mkv\"></video>');}</script>"))
                    "/film.mkv" -> MockResponse.Builder().addHeader("Content-Type", "video/x-matroska").addHeader("Accept-Ranges", "bytes").body(Buffer().write(mkv)).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        inst.runOnMainSync {
            WebsiteTab.closeAll(); SavedSites.init(ctx)
            SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) }
            BrowserFilters.setFilterAds(ctx, true)
        }
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.closeAll(); SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) }; BrowserFilters.setFilterAds(ctx, true) }
        runCatching { server.close() }
    }

    private fun js(web: WebView, code: String): String {
        val latch = CountDownLatch(1)
        var out = ""
        inst.runOnMainSync { web.evaluateJavascript(code) { out = it ?: ""; latch.countDown() } }
        latch.await(10, TimeUnit.SECONDS)
        return out.trim('"')
    }
    private fun web(): WebView { val w = WebsiteTab.tab.value?.keep?.webViewForTest; assertNotNull("no kept WebView", w); return w!! }
    private fun title() = runCatching { js(web(), "document.title") }.getOrDefault("")
    private fun found(): List<String> = WebsiteTab.tab.value?.keep?.found?.map { it.url }.orEmpty()

    private fun point(w: WebView, id: String): Pair<Int, Int> {
        val r = js(w, "(function(){var r=document.getElementById('$id').getBoundingClientRect();return (r.left+r.width/2)+','+(r.top+Math.min(r.height/2,80));})()")
        val parts = r.split(',').mapNotNull { it.toFloatOrNull() }
        assertTrue("no element '$id' (got '$r')", parts.size == 2)
        val loc = IntArray(2)
        var scale = 1f
        inst.runOnMainSync { w.getLocationOnScreen(loc); scale = w.resources.displayMetrics.density }
        return (loc[0] + parts[0] * scale).toInt() to (loc[1] + parts[1] * scale).toInt()
    }

    private fun open(name: String, path: String, title: String) {
        inst.runOnMainSync { SavedSites.add(ctx, "$local$path", name) }
        assertTrue("no $name row", waitFor(15_000) { hasText(name) })
        compose.onAllNodesWithText(name, substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the website page did not open", waitFor(10_000) { has("browser_bar") })
        assertTrue("$name never loaded; requests=$paths", waitFor(20_000) { title() == title })
        Thread.sleep(800)
    }

    @Test fun adGatedAndWebViewShyPlayersAreFound() {
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.WEBSITE) } } }
        compose.waitForIdle()

        // ad_gate
        open("YuGate", "/gate", "Yu Gate")
        val (x, y) = point(web(), "unlock")
        FirstRun.shell("input tap $x $y")
        val unlocked = waitFor(10_000) { title() == "Yu Unlocked" }
        val stream = waitFor(15_000) { found().any { "/px/hls" in it } }
        check("ad_gate", unlocked && stream && !asked("127.0.0.1/adpop"), "title=${title()} found=${found()} requests=$paths")
        FirstRun.shot("gr37det_gate")

        // plain_ua
        inst.runOnMainSync { WebsiteTab.closeAll() }
        compose.waitForIdle()
        open("YuCine", "/cine", "Yu Cine")
        val ua = js(web(), "navigator.userAgent")
        val mkvFound = waitFor(20_000) { found().any { it.endsWith("/film.mkv") } }
        check("plain_ua", "; wv" !in ua && "Version/4.0" !in ua && asked("localhost/film.mkv") && mkvFound, "ua=$ua found=${found()} requests=$paths")
        FirstRun.shot("gr37det_cine")

        log("GR37_DET_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("failed: $failed", failed.isEmpty())
    }
}
