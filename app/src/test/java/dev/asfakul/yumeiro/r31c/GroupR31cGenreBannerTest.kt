/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.screens.online.Discover
import dev.asfakul.yumeiro.ui.screens.online.FeedCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * r31c group P (item 6): each genre card wears a picture of its own (never the blockbuster every genre shares), and a
 * stream banner's title takes one line with an ellipsis, its caption two at most.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31cGenreBannerTest {
    @get:Rule val rule = createComposeRule()
    private val long = "The Remarkably Long Title Of A Stream That Would Wrap Over Three Lines On A Phone Banner Easily"

    @Test fun a_genreArtSkipsAPictureAnotherGenreWears() {
        val top = listOf("blockbuster.jpg", "second.jpg", "third.jpg")
        assertEquals("the most popular title first", "blockbuster.jpg", Discover.pickGenreArt(top, emptySet()))
        assertEquals("the next title when the first is worn", "second.jpg", Discover.pickGenreArt(top, setOf("blockbuster.jpg")))
        assertNull("never another genre's image", Discover.pickGenreArt(top, top.toSet()))
        assertNull("blank backdrops do not count", Discover.pickGenreArt(listOf("", " "), emptySet()))
    }

    @Test fun b_genreCardsRecordTheirPicture() {
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/DiscoverPages.kt").readText()
        assertTrue("the card picks through pickGenreArt", "Discover.pickGenreArt(" in src && "genreArtUsed +=" in src)
        assertTrue("no plain first-backdrop pick", "firstOrNull { it.backdrop != null }" !in src)
    }

    private fun lines(text: String): List<Int> = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().map { n ->
        val out = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        out.first().lineCount
    }

    @Test fun c_feedBannerTitleIsOneLineCaptionTwo() {
        val item = OnlineItem(long, "https://example.org/x", "Test Source", null, type = "Anime")
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { FeedCard(item, horizontal = false, onClick = {}, onChannel = {}) } } }
        rule.waitForIdle()
        val got = lines(long)
        assertEquals("banner title + caption: $got", 2, got.size)
        assertEquals("the title on the banner art is one line", 1, got[0])
        assertTrue("the caption under the banner is at most two lines: $got", got[1] in 1..2)
    }

    @Test fun d_upcomingBannerTitleOneLine() {
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/UpcomingBanner.kt").readText()
        assertTrue(Regex("Text\\(e\\.title[^\\n]*maxLines = BANNER_TITLE_LINES").containsMatchIn(src))
        val feed = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/OnlineFeed.kt").readText()
        assertTrue("one line on banner art", Regex("BANNER_TITLE_LINES = 1\\b").containsMatchIn(feed))
        assertTrue("no three-line banner title", "fontSize = 17.sp, lineHeight = 21.sp, maxLines = 3" !in feed)
    }
}
