/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.online.web.BrowseShield
import dev.asfakul.yumeiro.online.web.BrowseShield.Level
import dev.asfakul.yumeiro.online.web.BrowseShield.Tap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R28 item 45: the Websites browser's tap shield rules (cinefreak.net pop-unders and redirect loop). */
class GroupR28BrowserAdsTest {
    private val page = "https://cinefreak.net/movie/123"

    @Test fun popUnderLoadersAreRecognised() {
        assertTrue(BrowseShield.popunderLoader("https://d3h4vtr7axmx3p.cloudfront.net/?rtvhd=1541992"))
        assertTrue(BrowseShield.popunderLoader("https://d3h4vtr7axmx3p.cloudfront.net?abc=12345"))
        // Real CloudFront assets have a path.
        assertFalse(BrowseShield.popunderLoader("https://d3h4vtr7axmx3p.cloudfront.net/static/app.js?v=1541992"))
        assertFalse(BrowseShield.popunderLoader("https://cdn.example.com/?rtvhd=1541992"))
    }

    @Test fun listsBlockOtherSitesOnly() {
        val listed = { h: String -> h.endsWith("adnet.example") || h.endsWith("cinefreak.net") }
        assertTrue(BrowseShield.blockRequest(page, "https://pop.adnet.example/x.js", listed))
        assertFalse("the site's own hosts stay", BrowseShield.blockRequest(page, "https://img.cinefreak.net/p.jpg", listed))
        assertTrue(BrowseShield.blockRequest(page, "https://d3h4vtr7axmx3p.cloudfront.net/?rtvhd=1541992") { false })
        assertFalse(BrowseShield.blockRequest(page, "https://cdn.jsdelivr.net/npm/x.js") { false })
    }

    @Test fun aTapFollowedByAJumpElsewhereIsAHijack() {
        val now = 10_000L
        // Tap on the page (not a link) → the page goes to an ad site: hijack.
        assertTrue(BrowseShield.hijack(page, "https://win.adnet.example/?x=1", Tap(now - 200, null), now, false))
        // Tap on a link to the site's own page → an ad script sends the page elsewhere: hijack.
        assertTrue(BrowseShield.hijack(page, "https://win.adnet.example/", Tap(now - 200, "https://cinefreak.net/movie/124"), now, false))
        // Tap on a link to another site → going there is what the person asked for.
        assertFalse(BrowseShield.hijack(page, "https://www.imdb.com/title/tt1", Tap(now - 200, "https://imdb.com/title/tt1"), now, false))
        // Same site, a server redirect, or no tap just before: not a hijack.
        assertFalse(BrowseShield.hijack(page, "https://cinefreak.net/movie/124", Tap(now - 200, null), now, false))
        assertFalse(BrowseShield.hijack(page, "https://mirror.example/", Tap(now - 200, null), now, true))
        assertFalse(BrowseShield.hijack(page, "https://win.adnet.example/", Tap(now - 5_000, null), now, false))
        assertFalse(BrowseShield.hijack(page, "https://win.adnet.example/", null, now, false))
    }

    @Test fun pageWindowsOpenOnlyAfterARealTapAndNeverForAds() {
        val now = 10_000L
        val tap = Tap(now - 100, null)
        assertTrue(BrowseShield.allowWindow(page, "https://cinefreak.net/download/1", tap, now, foreign = false, ad = false, level = Level.STANDARD))
        assertTrue(BrowseShield.allowWindow(page, "https://drive.example/file/1", tap, now, foreign = false, ad = false, level = Level.STANDARD))
        assertFalse("from another site's tap listener", BrowseShield.allowWindow(page, "https://drive.example/file/1", tap, now, foreign = true, ad = false, level = Level.STANDARD))
        assertFalse("an ad", BrowseShield.allowWindow(page, "https://win.adnet.example/", tap, now, foreign = false, ad = true, level = Level.STANDARD))
        assertFalse("no tap", BrowseShield.allowWindow(page, "https://cinefreak.net/download/1", null, now, foreign = false, ad = false, level = Level.STANDARD))
        assertFalse("strict: other site", BrowseShield.allowWindow(page, "https://drive.example/file/1", tap, now, foreign = false, ad = false, level = Level.STRICT))
        assertTrue("strict: the tapped link", BrowseShield.allowWindow(page, "https://drive.example/file/1", Tap(now - 100, "https://drive.example/file/1"), now, foreign = false, ad = false, level = Level.STRICT))
        assertFalse("not a web address", BrowseShield.allowWindow(page, "javascript:void(0)", tap, now, foreign = false, ad = false, level = Level.STANDARD))
    }

    @Test fun theScriptNamesOnlyCleanStrictSites() {
        val js = BrowseShield.script(listOf("cinefreak.net", "bad'];alert(1);//"))
        assertTrue(js.contains("['cinefreak.net']"))
        assertFalse(js.contains("alert(1)"))
        assertTrue(BrowseShield.script(emptyList()).contains("var STRICT=[].indexOf"))
    }
}
