/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.web.BrowserCheck
import dev.asfakul.yumeiro.sources.js.JsBridge
import dev.asfakul.yumeiro.sources.js.JsPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 A5 (#74 item 7, "STREMIO AND VEGA ADDONS CHECK IT"). On the phone the real Vega repo's 1cinevood provider
 * found home and search, but every title failed: its site answers 403 (Cloudflare), the provider then asks the app
 * for `openWebView(url, { waitForCookie: "cf_clearance" })` and retries with the cookies it gets, and Yumeiro's
 * runtime refused that call outright. katmovies and the hubcloud / gdflix link extractors (used by many Vega
 * providers) do the same. Now the call is answered by Yumeiro's own site check and the cookies go back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VegaSiteCheckTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val oldChecker = ScriptHost.checker
    private val oldCookies = ScriptHost.cookieReader
    private fun host() = ScriptHost(JsBridge(context, OkHttpClient(), JsPreferences(context, "vega-check")), ScriptHost.KvStore(context, "vega-check"), "vega-check",
        System.currentTimeMillis() + 60_000)

    @After fun tearDown() { ScriptHost.checker = oldChecker; ScriptHost.cookieReader = oldCookies }

    @Test fun openWebViewGetsTheSiteCheckCookies() {
        val asked = mutableListOf<String>()
        ScriptHost.checker = { url, _ -> asked += url; BrowserCheck.Clearance(linkedMapOf("cf_clearance" to "abc", "sid" to "9"), "UA-Test") }
        val out = host().handle("web_check", "[\"https://1.1.1.1/movie/x/\"]") as String
        val o = Json.parseToJsonElement(out).jsonObject
        assertEquals(listOf("https://1.1.1.1/movie/x/"), asked)
        assertEquals("cf_clearance=abc; sid=9", o["cookies"]!!.jsonPrimitive.content)
        assertEquals("cf_clearance=abc; sid=9", o["cookie"]!!.jsonPrimitive.content)
        assertEquals("UA-Test", o["userAgent"]!!.jsonPrimitive.content)
        assertEquals("https://1.1.1.1/movie/x/", o["url"]!!.jsonPrimitive.content)
    }

    @Test fun aCheckNotPassedAnswersNothing() {
        ScriptHost.checker = { _, _ -> null }
        assertEquals("", host().handle("web_check", "[\"https://1.1.1.1/movie/x/\"]"))
    }

    @Test fun neverChecksPrivateOrNonWebAddresses() {
        var called = false
        ScriptHost.checker = { _, _ -> called = true; BrowserCheck.Clearance(mapOf("a" to "b"), "UA") }
        for (u in listOf("http://127.0.0.1/", "http://192.168.1.1/admin", "file:///data/data/x", "javascript:alert(1)"))
            assertEquals(u, "", host().handle("web_check", "[\"$u\"]"))
        assertFalse(called)
    }

    @Test fun getCookiesReadsTheWebViewJar() {
        ScriptHost.cookieReader = { "cf_clearance=abc; theme=dark; broken" }
        val o = Json.parseToJsonElement(host().handle("web_cookies", "[\"https://1.1.1.1/\"]") as String).jsonObject
        assertEquals(setOf("cf_clearance", "theme"), o.keys)
        assertEquals("abc", o["cf_clearance"]!!.jsonPrimitive.content)
        assertEquals("{}", host().handle("web_cookies", "[\"http://10.0.0.2/\"]"))
    }

    @Test fun runtimeAsksTheHostInsteadOfRefusing() {
        val js = context.assets.open("js/provider_runtime.js").bufferedReader().readText()
        assertTrue(js.contains("host(\"web_check\""))
        assertTrue(js.contains("host(\"web_cookies\""))
        assertFalse(js.contains("This source needs a browser page; open it from the source's site"))
    }
}
