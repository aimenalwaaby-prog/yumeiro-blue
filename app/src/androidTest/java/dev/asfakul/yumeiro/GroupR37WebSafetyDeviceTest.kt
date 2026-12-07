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
import dev.asfakul.yumeiro.online.web.WebSafety
import dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebsiteTab
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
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
 * r37 item 30 (Website settings: ad blocking and WebView safety) on a real WebView with a local server as two sites
 * (localhost = the site, 127.0.0.1 = another site): manual blocklist, whitelist, the pop-up prompt (Allow once,
 * Block always never asks again), and redirects held unless the host is an allowed redirect link.
 * Log tag YuR37Safe; `GR37_SAFE <check> PASS|FAIL` per check and `GR37_SAFE_RESULT`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR37WebSafetyDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private fun log(s: String) = Log.i("YuR37Safe", s)
    private fun has(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(ms: Long, what: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(what).getOrDefault(false) }; true }.getOrDefault(false)
    private val local get() = server.url("/").toString().trimEnd('/')
    private val other get() = local.replace("localhost", "127.0.0.1")
    private fun asked(p: String) = synchronized(paths) { paths.any { it == p } }
    private val failed = ArrayList<String>()
    private fun check(name: String, ok: Boolean, detail: String = "") {
        log("GR37_SAFE $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) { failed += name; FirstRun.shot("gr37safe_fail_$name") }
    }

    private fun html(title: String, head: String, body: String) = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>$title</title>$head</head>" +
        "<body style=\"margin:0;background:#111;color:#eee;font:16px sans-serif\">$body</body></html>"
    private val big = "display:block;height:22vh;background:#244;color:#fff;font-size:22px;padding:12px;margin:8px"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                paths += "${request.url.host}$path"
                fun page(b: String) = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(b).build()
                return when (path) {
                    // The site: an image from another host, a target=_blank link to another site, and a timed redirect.
                    "/img" -> page(html("Yu Img", "", "<img src=\"$other/m" + request.url.queryParameter("n") + ".png\"><div id=\"plain\" style=\"$big\">Image page</div>"))
                    "/pop" -> page(html("Yu Pop", "", "<button id=\"pop\" onclick=\"window.open('$other/popup')\" style=\"$big\">Open the other site</button>"))
                    "/redir" -> page(html("Yu Redir", "<script>setTimeout(function(){location.href='$other/allowed';},800);</script>", "<h1>Redirecting</h1>"))
                    "/popup" -> page(html("Yu Popup", "", "<h1>Popup</h1>"))
                    "/allowed" -> page(html("Yu Allowed", "", "<h1>Allowed</h1>"))
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        inst.runOnMainSync {
            WebsiteTab.closeAll(); SavedSites.init(ctx)
            SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) }
            BrowserFilters.setFilterAds(ctx, true); BrowserFilters.setStopRedirects(ctx, true); WebSafety.setBlockPopups(ctx, true); clean()
        }
    }

    private fun clean() {
        WebSafety.start(ctx)
        WebSafety.manualList().forEach { WebSafety.removeManual(ctx, it) }
        WebSafety.whitelist().forEach { WebSafety.removeWhite(ctx, it) }
        WebSafety.allowedRedirects().forEach { WebSafety.removeRedirect(ctx, it) }
        WebSafety.popupExceptions().forEach { WebSafety.removePopup(ctx, it.first) }
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.closeAll(); SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) }; BrowserFilters.setFilterAds(ctx, true); clean() }
        runCatching { server.close() }
    }

    private fun show() {
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.WEBSITE) } } }
        compose.waitForIdle()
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

    /** Screen point at the centre of the page element [id]. */
    private fun point(w: WebView, id: String): Pair<Int, Int> {
        val r = js(w, "(function(){var r=document.getElementById('$id').getBoundingClientRect();return (r.left+r.width/2)+','+(r.top+Math.min(r.height/2,80));})()")
        val parts = r.split(',').mapNotNull { it.toFloatOrNull() }
        assertTrue("no element '$id' on ${runCatching { js(w, "location.href") }.getOrDefault("?")} (got '$r')", parts.size == 2)
        val (cx, cy) = parts
        val loc = IntArray(2)
        var scale = 1f
        inst.runOnMainSync { w.getLocationOnScreen(loc); scale = w.resources.displayMetrics.density }
        return (loc[0] + cx * scale).toInt() to (loc[1] + cy * scale).toInt()
    }
    private fun tapElement(w: WebView, id: String) { val (x, y) = point(w, id); FirstRun.shell("input tap $x $y"); Thread.sleep(600) }
    private fun longPress(w: WebView, id: String) { val (x, y) = point(w, id); FirstRun.shell("input swipe $x $y $x $y 1200"); Thread.sleep(600) }

    private fun open(path: String, title: String) {
        inst.runOnMainSync { SavedSites.add(ctx, "$local$path", "YuSafe") }
        show()
        assertTrue("no YuSafe row", waitFor(15_000) { hasText("YuSafe") })
        compose.onAllNodesWithText("YuSafe", substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the website page did not open", waitFor(10_000) { has("browser_bar") })
        assertTrue("$title never loaded; requests=$paths", waitFor(20_000) { title() == title })
    }
    private fun load(url: String, title: String) { inst.runOnMainSync { web().loadUrl(url) }; waitFor(20_000) { title() == title }; Thread.sleep(800) }

    @Test fun manualBlocklistWhitelistPopupsAndRedirects() {
        // manual_block: "Always block this domain" stops the other host's image on any site.
        inst.runOnMainSync { WebSafety.addManual(ctx, "127.0.0.1") }
        open("/img?n=1", "Yu Img")
        Thread.sleep(2_000)
        check("manual_block", !asked("127.0.0.1/m1.png"), "requests=$paths")
        // whitelist: the same host whitelisted (it leaves the blocklist) loads again.
        inst.runOnMainSync { WebSafety.addWhite(ctx, "127.0.0.1") }
        load("$local/img?n=2", "Yu Img")
        check("whitelist", waitFor(8_000) { asked("127.0.0.1/m2.png") }, "requests=$paths")
        inst.runOnMainSync { WebSafety.removeWhite(ctx, "127.0.0.1") }
        FirstRun.shot("gr37safe_lists")

        // popup_prompt: a tapped window to another site asks; Allow once opens it.
        load("$local/pop", "Yu Pop")
        val w = web()
        tapElement(w, "pop")
        val asks = waitFor(8_000) { has("popup_ask") }
        check("popup_prompt", asks && !asked("127.0.0.1/popup") && has("popup_ask_once") && has("popup_ask_always") && has("popup_ask_block"), "requests=$paths")
        FirstRun.shot("gr37safe_prompt")
        if (asks) {
            compose.onAllNodesWithTag("popup_ask_once", true).onFirst().performClick()
            check("popup_once", waitFor(15_000) { asked("127.0.0.1/popup") }, "requests=$paths")
            check("popup_once_not_saved", WebSafety.popupRule("$other/popup") == null)
        }
        // popup_block_always: Block always is saved and never asks again.
        WebsiteTab.tabs.value.firstOrNull { it.keep.address.endsWith("/pop") || it.keep.pageUrl.endsWith("/pop") }?.let { t -> inst.runOnMainSync { WebsiteTab.switchTo(t.id) } }
        compose.waitForIdle(); waitFor(10_000) { title() == "Yu Pop" }
        // The allowed window may have opened in the same tab (the page's address is then the pop-up's): go back to the page.
        if (title() != "Yu Pop") load("$local/pop", "Yu Pop")
        Thread.sleep(800)
        paths.clear()
        tapElement(web(), "pop")
        if (waitFor(8_000) { has("popup_ask") }) compose.onAllNodesWithTag("popup_ask_block", true).onFirst().performClick()
        compose.waitForIdle()
        check("popup_block_saved", WebSafety.popupRule("$other/popup") == WebSafety.Popup.BLOCK)
        tapElement(web(), "pop")
        Thread.sleep(2_000)
        check("popup_block_silent", !has("popup_ask") && !asked("127.0.0.1/popup"), "requests=$paths")

        // redirect_held / redirect_allowed: a page sending itself to another site is held, unless the host is allowed.
        load("$local/redir", "Yu Redir")
        Thread.sleep(2_500)
        check("redirect_held", title() == "Yu Redir" && !asked("127.0.0.1/allowed"), "title=${title()} requests=$paths")
        inst.runOnMainSync { WebSafety.addRedirect(ctx, "127.0.0.1") }
        load("$local/redir", "Yu Redir")
        check("redirect_allowed", waitFor(10_000) { title() == "Yu Allowed" }, "title=${title()} requests=$paths")
        FirstRun.shot("gr37safe_redirect")
        log("GR37_SAFE_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("failed: $failed", failed.isEmpty())
    }
}
