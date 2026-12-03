/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r32

import dev.asfakul.yumeiro.ui.components.PageChrome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r32 item 18: one scroll-to-hide rule and one see-through dock for every bar page. */
class GroupR32ChromeTest {
    private fun src(path: String) = File("src/main/java/dev/asfakul/yumeiro/$path").readText()

    @Test fun hidesOnScrollDownAndReturnsOnlyAtTheTop() {
        assertTrue("scrolling down hides", PageChrome.nextHidden(consumedY = -30f, leftY = 0f, travelled = -30f, wasHidden = false))
        assertTrue("scrolling up mid-page keeps it hidden", PageChrome.nextHidden(consumedY = 20f, leftY = 0f, travelled = -400f, wasHidden = true))
        assertFalse("back at the start shows it", PageChrome.nextHidden(consumedY = 20f, leftY = 0f, travelled = 0f, wasHidden = true))
        assertFalse("pulling past the top shows it", PageChrome.nextHidden(consumedY = 0f, leftY = 15f, travelled = -200f, wasHidden = true))
        assertFalse("no movement leaves it shown", PageChrome.nextHidden(consumedY = 0f, leftY = 0f, travelled = 0f, wasHidden = false))
    }

    @Test fun everyTabPageListClearsTheDock() {
        // Every main list of a bar page pads its last row by the dock (the page itself runs under it).
        mapOf(
            "ui/screens/music/MusicMix.kt" to 2, "ui/screens/music/MusicScreen.kt" to 4,
            "ui/screens/youtube/YouTubeScreens.kt" to 4, "ui/screens/youtube/YtMusicBrowse.kt" to 3,
            "ui/screens/stream/StreamScreen.kt" to 3, "ui/screens/video/VideoScreen.kt" to 3,
            "ui/screens/library/LibraryScreen.kt" to 2, "ui/screens/library/ReadingPage.kt" to 1,
            "ui/screens/library/LibraryDesign.kt" to 1, "ui/screens/settings/SettingsScreen.kt" to 2,
            "ui/screens/online/OnlineHuePage.kt" to 1,
        ).forEach { (f, n) ->
            val got = Regex("dockPadding\\(").findAll(src(f)).count()
            assertTrue("$f: $got of $n lists clear the dock", got >= n)
        }
        val app = src("ui/screens/MTPlayerApp.kt")
        assertTrue("tab pages run under the dock on phones", app.contains("if (!tvLayout) 0.dp else maxOf(tabBottomH"))
        assertTrue("the pages provide the dock height", app.contains("LocalDockInset provides dockInset"))
        assertTrue("every tab page follows the scroll rule", app.contains("Modifier.nestedScroll(dev.asfakul.yumeiro.ui.components.PageChrome.connection)"))
    }
}
