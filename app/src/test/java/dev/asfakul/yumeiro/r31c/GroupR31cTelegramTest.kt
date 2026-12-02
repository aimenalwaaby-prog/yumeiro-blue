/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.sites.TelegramDeletePage
import dev.asfakul.yumeiro.ui.screens.sites.TelegramDock
import dev.asfakul.yumeiro.ui.screens.sites.TelegramNav
import dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen
import dev.asfakul.yumeiro.ui.screens.watch.StreamWatch
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r31c group V (item 16) "Telegram — Logged in: own bottom nav Home, Chat, Channel, Delete Page (clear storage);
 * remove the Telegram logo; videos open in the normal stream player with Download".
 *  a the signed-in dock: the app's dock with Home, Chats, Channels, Delete, each link opening its page;
 *  b the hub header has no Telegram logo, and signed out there is no Delete page or own dock;
 *  c the Delete page shows the storage and its Clear button;
 *  d a signed-in video is a stream in the player (its "tg:" id) and the player's Download saves it from its own link.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class GroupR31cTelegramTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun shows(t: String) = rule.onAllNodesWithText(t, substring = false, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun a_signedInDockHasFourLinks() {
        var picked = -1
        rule.setContent { MTPlayerTheme { TelegramDock(current = TelegramNav.HOME) { picked = it } } }
        rule.waitForIdle()
        assertEquals("one dock", 1, count("mt_bottom_navigation_bar"))
        assertEquals(listOf("tg_nav_home", "tg_nav_chats", "tg_nav_channels", "tg_nav_delete"), TelegramNav.tags)
        for (t in TelegramNav.tags) assertTrue("link $t", has(t))
        TelegramNav.tags.forEachIndexed { i, t ->
            rule.onNodeWithTag(t, true).performClick(); rule.waitForIdle()
            if (i != TelegramNav.HOME) assertEquals("$t opens page $i", i, picked)
        }
        assertEquals(TelegramNav.DELETE, TelegramNav.lastTab(ownDock = true))
        assertEquals(TelegramNav.CHANNELS, TelegramNav.lastTab(ownDock = false))
    }

    @Test fun b_noLogoAndNoDockSignedOut() {
        rule.setContent { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.TELEGRAM) } }
        rule.waitForIdle()
        assertTrue("Telegram page", has("telegram_screen"))
        assertFalse("no Telegram logo in the header", has("tg_brand"))
        assertFalse("signed out: no own dock", has("tg_dock") || has("tg_nav_delete"))
        assertFalse("the app's dock is not pushed aside", dev.asfakul.yumeiro.ui.navigation.InnerPage.open.value)
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/sites/TelegramHome.kt").readText()
        assertFalse("header logo gone from the source", src.contains("\"tg_brand\""))
    }

    @Test fun c_deletePageClearsStorage() {
        rule.setContent { MTPlayerTheme { TelegramDeletePage() } }
        rule.waitForIdle()
        assertTrue("Delete page", has("tg_delete_page"))
        assertTrue("storage card and Clear", has("tg_storage") && has("tg_storage_clear") && has("tg_storage_size"))
    }

    @Test fun d_signedInVideosUseTheStreamPlayerWithDownload() {
        val app = File("src/main/java/dev/asfakul/yumeiro/ui/screens/MTPlayerApp.kt").readText()
        val line = app.lineSequence().first { it.contains("val isStream =") }
        assertTrue("tg: ids are streams ($line)", line.contains("\"tg:\""))
        val lib = File("src/main/java/dev/asfakul/yumeiro/ui/screens/sites/TelegramLibraryUi.kt").readText()
        val play = lib.substring(lib.indexOf("fun play(context: Context, s: TgSession"), lib.indexOf("fun download(context: Context, s: TgSession"))
        assertTrue("play leaves its Download with the player", play.contains("StreamWatch.setSave(req.url)") && play.contains("download(c, s, v, chatTitle)"))
        var saved = 0
        val url = "http://127.0.0.1:1/tg/r31c_v.mp4"
        StreamWatch.setSave(url) { saved++ }
        StreamWatch.save(ctx, StreamRequest(url = url, title = "v"), url)
        assertEquals("Download used the video's own save", 1, saved)
    }
}
