/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.ui.screens.sites.SiteGo
import dev.asfakul.yumeiro.ui.screens.stream.BrowserAddressField
import dev.asfakul.yumeiro.ui.screens.stream.BrowserBar
import dev.asfakul.yumeiro.ui.screens.stream.BrowserFindBar
import dev.asfakul.yumeiro.ui.screens.stream.BrowserTools
import dev.asfakul.yumeiro.ui.screens.stream.DESKTOP_UA
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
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
 * B9 (issue #74 item 9: "MAKE BROWSER IMPROVEMENT (MAKE IT LIKE CHROME)"). What Chrome on Android has and the
 * browser lacked: Share / Copy link / Find in page / Desktop site in the menu, a find bar with "n/m" and
 * previous / next, an address bar you can type a link or a search into, and pull down at the top to reload.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class BrowserChromeLikeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun menuOffersChromesPageActions() {
        val hits = mutableListOf<String>()
        var desktop by mutableStateOf(false)
        rule.setContent {
            MTPlayerTheme {
                BrowserBar(
                    canBack = false, canForward = false, picking = false,
                    onBack = {}, onForward = {}, onReload = {}, onBlock = {}, onOpenOutside = {}, accent = Color.Green,
                    tabCount = 1, onTabs = {},
                    onShare = { hits += "share" }, onCopyLink = { hits += "copy" }, onFind = { hits += "find" },
                    desktopOn = desktop, onDesktop = { hits += "desktop"; desktop = !desktop },
                )
            }
        }
        for ((tag, name) in listOf("browser_menu_share" to "share", "browser_menu_copy" to "copy", "browser_menu_find" to "find", "browser_menu_desktop" to "desktop")) {
            rule.onNodeWithTag("browser_menu").performClick()
            rule.waitForIdle()
            assertTrue("$tag in the menu", rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty())
            rule.onNodeWithTag(tag, true).performClick()
            rule.waitForIdle()
            assertEquals(name, hits.last())
        }
        assertTrue("Desktop site toggled on", desktop)
        rule.onNodeWithTag("browser_menu").performClick(); rule.waitForIdle()
        val state = rule.onNodeWithTag("browser_menu_desktop", true).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.StateDescription)
        assertEquals("On", state)
    }

    @Test fun findBarCountsAndSteps() {
        var q by mutableStateOf("")
        var count by mutableStateOf(0)
        var active by mutableStateOf(0)
        val steps = mutableListOf<String>()
        var closed = false
        rule.setContent {
            MTPlayerTheme {
                BrowserFindBar(query = q, onQuery = { q = it }, active = active, count = count,
                    onPrev = { steps += "prev" }, onNext = { steps += "next" }, onClose = { closed = true })
            }
        }
        rule.onNodeWithTag("browser_find_prev").assertIsNotEnabled()
        rule.onNodeWithTag("browser_find_field").performTextInput("naruto")
        rule.waitForIdle()
        assertEquals("naruto", q)
        assertEquals("0/0", text("browser_find_count"))
        count = 12; active = 2
        rule.waitForIdle()
        assertEquals("3/12", text("browser_find_count"))
        rule.onNodeWithTag("browser_find_next").performClick()
        rule.onNodeWithTag("browser_find_prev").performClick()
        rule.onNodeWithTag("browser_find_close").performClick()
        assertEquals(listOf("next", "prev"), steps)
        assertTrue(closed)
    }

    @Test fun addressBarOpensASiteOrASearch() {
        val went = mutableListOf<String>()
        rule.setContent { MTPlayerTheme { BrowserAddressField(url = "https://old.example/page", onGo = { went += it }, onCancel = {}) } }
        rule.onNodeWithTag("browser_address_field").performTextReplacement("example.com")
        rule.onNodeWithTag("browser_address_go").performClick()
        rule.onNodeWithTag("browser_address_field").performTextReplacement("one piece")
        rule.onNodeWithTag("browser_address_go").performClick()
        assertEquals(2, went.size)
        assertTrue(went[0], went[0].contains("example.com") && !SiteGo.isSearch(went[0]))
        assertTrue(went[1], SiteGo.isSearch(went[1]) && went[1].contains("one+piece"))
        // A search page shows its words again when the bar opens, like Chrome.
        assertEquals("one piece", BrowserTools.editText(went[1]))
        assertEquals("https://old.example/page", BrowserTools.editText("https://old.example/page"))
        assertNull(BrowserTools.target("   "))
    }

    @Test fun desktopSiteUserAgent() {
        assertEquals(DESKTOP_UA, BrowserTools.userAgentFor(true))
        assertNull(BrowserTools.userAgentFor(false))
        assertTrue(BrowserTools.isDesktop(DESKTOP_UA))
        assertFalse(BrowserTools.isDesktop("Mozilla/5.0 (Linux; Android 14) Mobile"))
        assertEquals("0/0", BrowserTools.findLabel(0, 0))
        assertEquals("1/4", BrowserTools.findLabel(0, 4))
    }

    @Test fun pullDownAtTheTopReloads() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val web = WebView(ctx)
        var reloads = 0
        val pulls = mutableListOf<Float>()
        var on = true
        BrowserTools.attachPull(web, enabled = { on }, onPull = { pulls += it }, onReload = { reloads++ })
        val far = BrowserTools.pullThreshold(ctx.resources.displayMetrics.density) + 40f
        fun gesture(dx: Float, dy: Float) {
            val t = SystemClock.uptimeMillis()
            fun ev(a: Int, x: Float, y: Float) = MotionEvent.obtain(t, t + 10, a, x, y, 0).also { web.dispatchTouchEvent(it); it.recycle() }
            ev(MotionEvent.ACTION_DOWN, 200f, 300f)
            for (i in 1..5) ev(MotionEvent.ACTION_MOVE, 200f + dx * i / 5, 300f + dy * i / 5)
            ev(MotionEvent.ACTION_UP, 200f + dx, 300f + dy)
        }
        gesture(0f, far)
        assertEquals("a long pull at the top reloads", 1, reloads)
        assertTrue("the sign followed the finger", pulls.any { it >= 1f })
        assertEquals("the sign goes away on release", 0f, pulls.last())
        gesture(0f, far / 3)
        assertEquals("a short pull does not", 1, reloads)
        gesture(far * 2, far)
        assertEquals("a sideways swipe does not", 1, reloads)
        gesture(0f, -far)
        assertEquals("scrolling down does not", 1, reloads)
        on = false
        gesture(0f, far)
        assertEquals("off while the page hides its parts / finds the video", 1, reloads)
    }

    private fun text(tag: String): String = rule.onNodeWithTag(tag, true).fetchSemanticsNode().config
        .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
}
