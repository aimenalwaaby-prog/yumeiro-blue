/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.ClipboardManager
import android.util.Log
import android.webkit.WebView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.web.SavedSites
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
 * B9 (issue #74 item 9: "MAKE BROWSER IMPROVEMENT (MAKE IT LIKE CHROME)") on a real WebView with a local site:
 *  address   tap the title / address, type another address, Go: that page opens in this tab.
 *  search    type words instead: the search page opens (the request is not sent; only the address is checked).
 *  find      Menu › Find in page, "banana": "1/3", Next: "2/3", close.
 *  desktop   Menu › Desktop site: the reload asks with the desktop user agent; off again: the phone's.
 *  copy      Menu › Copy link: the clipboard holds the page's address.
 *  pull      a real finger pull down from the top of the page reloads it.
 * Log tag YuR36Browser; `R36_BROWSER <check> PASS|FAIL` and `R36_BROWSER_RESULT`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR36BrowserChromeDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private val asks = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
    private fun log(s: String) = Log.i("YuR36Browser", s)
    private fun has(tag: String) = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(ms: Long, what: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(what).getOrDefault(false) }; true }.getOrDefault(false)
    private val local get() = server.url("/").toString().trimEnd('/')
    private fun count(path: String) = synchronized(asks) { asks.count { it.first == path } }
    private fun lastUa(path: String) = synchronized(asks) { asks.lastOrNull { it.first == path }?.second.orEmpty() }
    private val failed = ArrayList<String>()
    private fun check(name: String, ok: Boolean, detail: String = "") {
        log("R36_BROWSER $name ${if (ok) "PASS" else "FAIL"} $detail")
        if (!ok) { failed += name; FirstRun.shot("r36browser_fail_$name") }
    }

    private fun html(title: String, body: String) = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>$title</title></head>" +
        "<body style=\"margin:0;background:#111;color:#eee;font:18px sans-serif;padding:12px\">$body</body></html>"

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                asks += path to (request.headers["User-Agent"] ?: "")
                fun page(b: String) = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").addHeader("Cache-Control", "no-store").body(b).build()
                return when (path) {
                    "/a" -> page(html("Yu Alpha", "<h1>Alpha</h1><p>One banana here.</p><p>Second banana there.</p><p>Third banana at the end.</p>"))
                    "/b" -> page(html("Yu Beta", "<h1>Beta</h1><p>The second page.</p>"))
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        inst.runOnMainSync { WebsiteTab.closeAll(); SavedSites.init(ctx); SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) } }
    }

    @After fun tearDown() {
        inst.runOnMainSync { WebsiteTab.closeAll(); SavedSites.sites.value.forEach { SavedSites.remove(ctx, it.url) } }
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
    private fun href() = runCatching { js(web(), "location.href") }.getOrDefault("")
    private fun text(tag: String) = runCatching {
        compose.onNodeWithTag(tag, true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    }.getOrDefault("")
    private fun menu(item: String) {
        compose.onNodeWithTag("browser_menu", true).performClick(); compose.waitForIdle()
        waitFor(5_000) { has(item) }
        compose.onNodeWithTag(item, true).performClick(); compose.waitForIdle()
    }

    @Test fun chromeLikeBrowser() {
        inst.runOnMainSync { SavedSites.add(ctx, "$local/a", "YuAlpha") }
        compose.setContent { CompositionLocalProvider(LocalTvMode provides Edition.isTv) { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.WEBSITE) } } }
        compose.waitForIdle()
        assertTrue("no YuAlpha row", waitFor(15_000) { hasText("YuAlpha") })
        compose.onAllNodesWithText("YuAlpha", substring = false, useUnmergedTree = true).onFirst().performClick()
        assertTrue("the website page did not open", waitFor(10_000) { has("browser_bar") })
        assertTrue("Alpha never loaded: $asks", waitFor(20_000) { title() == "Yu Alpha" })
        Thread.sleep(800)
        FirstRun.shot("r36browser_page")

        // find
        menu("browser_menu_find")
        val bar = waitFor(5_000) { has("browser_find_field") }
        if (bar) compose.onNodeWithTag("browser_find_field", true).performTextReplacement("banana")
        val first = bar && waitFor(10_000) { text("browser_find_count") == "1/3" }
        FirstRun.shot("r36browser_find")
        if (first) { compose.onNodeWithTag("browser_find_next", true).performClick(); compose.waitForIdle() }
        val second = first && waitFor(5_000) { text("browser_find_count") == "2/3" }
        check("find", first && second, "count=${text("browser_find_count")}")
        if (has("browser_find_close")) compose.onNodeWithTag("browser_find_close", true).performClick()
        compose.waitForIdle()

        // copy
        menu("browser_menu_copy")
        Thread.sleep(500)
        var clip = ""
        inst.runOnMainSync { clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }
        check("copy", clip.endsWith("/a"), "clip=$clip")

        // desktop
        val before = count("/a")
        menu("browser_menu_desktop")
        val desk = waitFor(15_000) { count("/a") > before } && lastUa("/a").contains("Windows NT")
        FirstRun.shot("r36browser_desktop")
        val before2 = count("/a")
        menu("browser_menu_desktop")
        val phone = waitFor(15_000) { count("/a") > before2 } && !lastUa("/a").contains("Windows NT")
        check("desktop", desk && phone, "ua=${lastUa("/a").take(80)}")
        waitFor(15_000) { title() == "Yu Alpha" }
        Thread.sleep(800)

        // pull: a real finger pull from the top of the page.
        val w = web()
        val loc = IntArray(2); var h = 0; var wd = 0
        inst.runOnMainSync { w.getLocationOnScreen(loc); h = w.height; wd = w.width }
        val before3 = count("/a")
        val x = loc[0] + wd / 2
        FirstRun.shell("input swipe $x ${loc[1] + 40} $x ${loc[1] + (h * 0.6).toInt()} 700")
        val pulled = waitFor(15_000) { count("/a") > before3 }
        check("pull", pulled, "asks=${count("/a")} before=$before3")
        waitFor(15_000) { title() == "Yu Alpha" }

        // address
        compose.onNodeWithTag("browser_address", true).performClick(); compose.waitForIdle()
        val field = waitFor(5_000) { has("browser_address_field") }
        FirstRun.shot("r36browser_address")
        if (field) {
            compose.onNodeWithTag("browser_address_field", true).performTextReplacement("$local/b")
            compose.onNodeWithTag("browser_address_go", true).performClick()
        }
        check("address", field && waitFor(20_000) { title() == "Yu Beta" }, "title=${title()} asks=$asks")

        // search
        compose.onNodeWithTag("browser_address", true).performClick(); compose.waitForIdle()
        if (waitFor(5_000) { has("browser_address_field") }) {
            compose.onNodeWithTag("browser_address_field", true).performTextReplacement("yumeiro naruto")
            compose.onNodeWithTag("browser_address_go", true).performClick()
        }
        val searched = waitFor(20_000) { href().contains("duckduckgo.com") && href().contains("naruto") || WebsiteTab.tab.value?.keep?.address.orEmpty().contains("duckduckgo.com") }
        check("search", searched, "href=${href()}")
        FirstRun.shot("r36browser_search")

        log("R36_BROWSER_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("failed: $failed", failed.isEmpty())
    }
}
