/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.addons.AdFilterLists
import dev.asfakul.yumeiro.addons.BlocklistDiscovery
import dev.asfakul.yumeiro.online.web.BrowseShield
import dev.asfakul.yumeiro.online.web.BrowserFilters
import dev.asfakul.yumeiro.online.web.HostSet
import dev.asfakul.yumeiro.online.web.PopupPolicy
import dev.asfakul.yumeiro.online.web.WebSafety
import dev.asfakul.yumeiro.ui.screens.sites.AdBlockingSheet
import dev.asfakul.yumeiro.ui.screens.sites.PopupAskDialog
import dev.asfakul.yumeiro.ui.screens.sites.WebSafetySheet
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 30: Website settings → advanced ad blocking and WebView safety. Pure rules, the list store (real files,
 * a local list server) and the settings screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebSafetyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    // region pure

    @Test fun hostSetKeepsHashesAndMatchesSuffixes() {
        val s = HostSet(2)
        repeat(5_000) { s.add("ads$it.example.com") }
        assertEquals(5_000, s.size)
        assertTrue("ads4999.example.com" in s)
        assertTrue("ADS17.Example.com" in s)
        assertFalse("ads5000.example.com" in s)
        assertEquals("a suffix hash is the hash of the shorter name", HostSet.hash("example.com"), HostSet.hash("x.example.com", 2))
        assertEquals(5_000, HostSet.of(s.hashes()).size)
    }

    @Test fun hostsFilesAndDomainListsParse() {
        val text = """
            # Title: StevenBlack
            127.0.0.1 localhost
            ::1 localhost
            0.0.0.0 0.0.0.0
            0.0.0.0 ads.tracker.example # inline note
            127.0.0.1	pop.example.net  more.example.org
            plain-domain.example.com
            *.wild.example.io
            adframe.js
            ||abp.example.com^
            @@||ok.abp.example.com^
            example.com##.banner
        """.trimIndent()
        val r = AdFilterLists.parse(text)
        assertEquals(setOf("ads.tracker.example", "pop.example.net", "more.example.org", "plain-domain.example.com", "wild.example.io", "abp.example.com"), r.block)
        assertEquals(setOf("ok.abp.example.com"), r.allow)
        val a = AdFilterLists.activeOf(listOf(r))
        assertTrue(AdFilterLists.blocks(a, "x.pop.example.net"))
        assertTrue(AdFilterLists.blocks(a, "abp.example.com"))
        assertFalse("exception", AdFilterLists.blocks(a, "ok.abp.example.com"))
        assertFalse(AdFilterLists.blocks(a, "example.com"))
        assertEquals(listOf(".banner"), AdFilterLists.selectorsFor(a, "www.example.com"))
        assertEquals(8, a.count)
    }

    @Test fun theRequestedListsAreOfferedAndAdBlockingIsOnByDefault() {
        val ids = AdFilterLists.LISTS.associateBy { it.id }
        for (id in listOf("stevenblack", "yoyo", "easylist", "ubo", "adguard_base", "adaway")) assertTrue(id, id in ids)
        assertTrue(ids.getValue("stevenblack").onByDefault && ids.getValue("yoyo").onByDefault && ids.getValue("adaway").onByDefault)
        assertTrue("language lists", AdFilterLists.LISTS.count { it.language != null } >= 10)
        assertTrue(AdFilterLists.LISTS.all { it.url.startsWith("https://") })
    }

    @Test fun hostsAndRedirectEntriesNormalise() {
        assertEquals("ads.example.com", WebSafety.normHost("https://Ads.Example.com:8443/x?y"))
        assertEquals("example.com", WebSafety.normHost("*.example.com"))
        assertNull(WebSafety.normHost("not a host"))
        assertNull(WebSafety.normHost("localhost"))
        assertEquals("filester", WebSafety.normRedirect(" Filester "))
        assertEquals("player.example.com", WebSafety.normRedirect("player.example.com"))
        assertNull("too short to be safe", WebSafety.normRedirect("ab"))
    }

    @Test fun oneWordAllowsEveryHostContainingIt() {
        val e = listOf("filester", "player.example.com")
        assertTrue(WebSafety.redirectAllowedBy(e, "https://filester.com/f/1"))
        assertTrue(WebSafety.redirectAllowedBy(e, "https://filester.gg/f/1"))
        assertTrue(WebSafety.redirectAllowedBy(e, "https://www.filester.sh/"))
        assertTrue(WebSafety.redirectAllowedBy(e, "https://cdn.player.example.com/v"))
        assertFalse(WebSafety.redirectAllowedBy(e, "https://example.com/"))
        assertFalse(WebSafety.redirectAllowedBy(e, "https://other.site/filester"))
    }

    @Test fun popupRulesMatchParentDomainsAndUserAgentModes() {
        val m = mapOf("drive.example" to WebSafety.Popup.ALLOW, "spam.example" to WebSafety.Popup.BLOCK)
        assertEquals(WebSafety.Popup.ALLOW, WebSafety.popupRuleIn(m, "https://files.drive.example/x"))
        assertEquals(WebSafety.Popup.BLOCK, WebSafety.popupRuleIn(m, "https://spam.example/"))
        assertNull(WebSafety.popupRuleIn(m, "https://new.example/"))
        val stock = "Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131 Mobile Safari/537.36"
        assertFalse(WebSafety.agentFor(WebSafety.Agent.AUTO, "", stock)!!.contains("; wv"))
        assertEquals(stock, WebSafety.agentFor(WebSafety.Agent.ANDROID, "", stock))
        assertEquals("MyAgent/1", WebSafety.agentFor(WebSafety.Agent.CUSTOM, " MyAgent/1 ", stock))
        assertFalse("empty custom falls back to Automatic", WebSafety.agentFor(WebSafety.Agent.CUSTOM, " ", stock)!!.contains("; wv"))
    }

    @Test fun popupBlockerOnlyLetsTheSitesOwnWindowsOpen() {
        val page = "https://movies.example/watch/1"
        val now = 10_000L
        val tap = BrowseShield.Tap(now - 100, null)
        fun allow(t: String, popups: Boolean, r: WebSafety.Popup? = null) =
            BrowseShield.allowWindow(page, t, tap, now, foreign = false, ad = false, level = BrowseShield.Level.STANDARD, popups = popups, rule = r)
        assertTrue("own site", allow("https://cdn.movies.example/dl", popups = true))
        assertFalse("other site asks", allow("https://drive.example/file", popups = true))
        assertTrue("always allowed", allow("https://drive.example/file", popups = true, r = WebSafety.Popup.ALLOW))
        assertFalse("always blocked even with the blocker off", allow("https://drive.example/file", popups = false, r = WebSafety.Popup.BLOCK))
        assertTrue("blocker off: a tapped window opens", allow("https://drive.example/file", popups = false))
    }

    @Test fun allowedRedirectsAreNotHeld() {
        val nav = PopupPolicy.navigation("https://site.example/a", "https://filester.gg/f", gesture = false, serverRedirect = false, stop = true, chainActive = false) { WebSafety.redirectAllowedBy(listOf("filester"), it) }
        assertEquals(PopupPolicy.Nav.Allow, nav)
        val held = PopupPolicy.navigation("https://site.example/a", "https://other.example/f", gesture = false, serverRedirect = false, stop = true, chainActive = false) { WebSafety.redirectAllowedBy(listOf("filester"), it) }
        assertTrue(held is PopupPolicy.Nav.Hold)
        assertEquals("subdomains still load", PopupPolicy.Nav.Allow, PopupPolicy.navigation("https://site.example/a", "https://cdn.site.example/b", false, false, true, false))
    }

    @Test fun discoveryReadsGithubAnswers() {
        val search = """{"items":[{"full_name":"a/lists","description":"Ad lists","stargazers_count":10,"license":{"spdx_id":"MIT"},"default_branch":"main"},
            {"full_name":"b/hosts","description":null,"stargazers_count":99,"license":null,"default_branch":"master"}]}"""
        val repos = BlocklistDiscovery.parseRepos(listOf(search, search))
        assertEquals(listOf("b/hosts", "a/lists"), repos.map { it.fullName })
        assertEquals("MIT", repos[1].licence)
        val files = """[{"name":"README.md","type":"file","size":10,"path":"README.md"},{"name":"hosts","type":"file","size":2000,"path":"hosts","download_url":"https://raw.githubusercontent.com/b/hosts/master/hosts"},
            {"name":"adblock","type":"dir","path":"adblock"},{"name":"pro.txt","type":"file","size":99999999,"path":"pro.txt","download_url":"https://x/pro.txt"}]"""
        val e = BlocklistDiscovery.parseEntries(files)
        assertEquals(listOf("adblock", "hosts"), e.map { it.name })
        assertTrue(e[0].dir)
    }

    // endregion

    // region on the phone

    @Test fun manualBlocklistAndWhitelistDecideOverTheLists() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().body("0.0.0.0 bad.adhost.example\n0.0.0.0 video-site.example.com\n").build())
            server.start()
            // A list address needs a dotted host: the server as 127.0.0.1, not "localhost".
            val url = server.url("/hosts.txt").toString().replace("://localhost", "://127.0.0.1")
            val n = AdFilterLists.addCustom(ctx, url, "Test hosts").getOrThrow()
            assertEquals(2, n)
            val id = AdFilterLists.customId(url)
            assertTrue(AdFilterLists.customLists(ctx).any { it.id == id })
            assertTrue(AdFilterLists.isBlocked(ctx, "bad.adhost.example"))
            assertTrue(AdFilterLists.isBlocked(ctx, "video-site.example.com"))
            assertTrue("rule count includes the list", AdFilterLists.ruleCount(ctx) >= 2)
            // AdAway-style whitelist entry wins over the list.
            WebSafety.addWhite(ctx, "video-site.example.com")
            assertFalse(AdFilterLists.isBlocked(ctx, "video-site.example.com"))
            WebSafety.removeWhite(ctx, "video-site.example.com")
            assertTrue(AdFilterLists.isBlocked(ctx, "video-site.example.com"))
            // Manual blocklist: always block this domain.
            assertFalse(AdFilterLists.isBlocked(ctx, "mine.example.org"))
            WebSafety.addManual(ctx, "https://mine.example.org/")
            assertTrue(AdFilterLists.isBlocked(ctx, "cdn.mine.example.org"))
            WebSafety.removeManual(ctx, "mine.example.org")
            assertFalse(AdFilterLists.isBlocked(ctx, "mine.example.org"))
            // Verification pages are never blocked, whatever a list says.
            WebSafety.addManual(ctx, "challenges.cloudflare.com")
            assertFalse(AdFilterLists.isBlocked(ctx, "challenges.cloudflare.com"))
            WebSafety.removeManual(ctx, "challenges.cloudflare.com")
            // Off = not used; the index file brings it back without parsing again.
            AdFilterLists.setEnabled(ctx, id, false)
            assertFalse(AdFilterLists.isBlocked(ctx, "bad.adhost.example"))
            AdFilterLists.setEnabled(ctx, id, true)
            assertTrue(AdFilterLists.isBlocked(ctx, "bad.adhost.example"))
            AdFilterLists.removeCustom(ctx, id)
            assertFalse(AdFilterLists.isBlocked(ctx, "bad.adhost.example"))
        }
    }

    @Test fun defaultsAreOnAndExceptionsCanBeUndone() {
        WebSafety.start(ctx)
        BrowserFilters.start(ctx)
        assertTrue("ad blocking on by default", BrowserFilters.filterAds.value)
        assertTrue("redirect blocker on by default", BrowserFilters.stopRedirects.value)
        assertTrue("pop-up blocker on by default", WebSafety.blockPopups.value)
        WebSafety.setPopup(ctx, "https://drive.example/x", WebSafety.Popup.ALLOW)
        assertEquals(WebSafety.Popup.ALLOW, WebSafety.popupRule("https://drive.example/file"))
        WebSafety.removePopup(ctx, "drive.example")
        assertNull(WebSafety.popupRule("https://drive.example/file"))
        WebSafety.setBlockPopups(ctx, false)
        assertFalse(WebSafety.blockPopups.value)
        WebSafety.setBlockPopups(ctx, true)
    }

    @Test fun webViewSafetyScreenAddsAndRemovesEntries() {
        WebSafety.start(ctx)
        rule.setContent { MTPlayerTheme { WebSafetySheet(onDismiss = {}) } }
        rule.onNodeWithTag("websafety_redirect_field").performScrollTo().performTextInput("filester")
        rule.onNodeWithTag("websafety_redirect_add").performClick()
        rule.waitForIdle()
        assertTrue("filester" in WebSafety.allowedRedirects())
        assertEquals(1, rule.onAllNodesWithTag("websafety_redirect_row").fetchSemanticsNodes().size)
        rule.onNodeWithTag("websafety_popup_kind_false").performScrollTo().performClick()
        rule.onNodeWithTag("websafety_popup_field").performScrollTo().performTextInput("spam.example")
        rule.onNodeWithTag("websafety_popup_add").performClick()
        rule.waitForIdle()
        assertEquals(WebSafety.Popup.BLOCK, WebSafety.popupRule("https://spam.example/"))
        rule.onNodeWithTag("websafety_popup_row_remove").performScrollTo().performClick()
        rule.onNodeWithTag("websafety_redirect_row_remove").performScrollTo().performClick()
        rule.waitForIdle()
        assertNull(WebSafety.popupRule("https://spam.example/"))
        assertTrue(WebSafety.allowedRedirects().isEmpty())
    }

    @Test fun adBlockingScreenShowsListsAndTheManualLists() {
        WebSafety.start(ctx)
        rule.setContent { MTPlayerTheme { AdBlockingSheet(onDismiss = {}) } }
        rule.onNodeWithTag("adblock_rule_count").assertExists()
        rule.onNodeWithTag("adblock_list_stevenblack_row").performScrollTo().assertIsOn()
        rule.onNodeWithTag("adblock_list_yoyo_row").performScrollTo().assertIsOn()
        rule.onNodeWithTag("adblock_manual_field").performScrollTo().performTextInput("ads.example.com")
        rule.onNodeWithTag("adblock_manual_add").performClick()
        rule.onNodeWithTag("adblock_white_field").performScrollTo().performTextInput("video-site.example.com")
        rule.onNodeWithTag("adblock_white_add").performClick()
        rule.waitForIdle()
        assertTrue(WebSafety.manuallyBlocked("x.ads.example.com"))
        assertTrue(WebSafety.whitelisted("video-site.example.com"))
        WebSafety.removeManual(ctx, "ads.example.com"); WebSafety.removeWhite(ctx, "video-site.example.com")
    }

    @Test fun popupPromptOffersTheThreeChoices() {
        var picked = ""
        rule.setContent { MTPlayerTheme { PopupAskDialog("drive.example", { picked = "once" }, { picked = "always" }, { picked = "block" }, { picked = "cancel" }) } }
        rule.onNodeWithTag("popup_ask_once").assertExists()
        rule.onNodeWithTag("popup_ask_block").assertExists()
        rule.onNodeWithTag("popup_ask_always").performClick()
        assertEquals("always", picked)
    }

    // endregion
}
