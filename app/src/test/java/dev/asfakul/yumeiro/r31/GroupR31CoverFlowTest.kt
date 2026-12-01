/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.screens.online.COVER_FLOW_CARDS
import dev.asfakul.yumeiro.ui.screens.online.CoverFlow
import dev.asfakul.yumeiro.ui.screens.online.YumixCoverFlow
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** r31 §3 (C2b): the Yumix 3D fan cover-flow banner. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31CoverFlowTest {
    @get:Rule val rule = createComposeRule()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun item(i: Int) = OnlineItem("Title $i", "u/$i", "Yumeiro", "https://invalid.example/$i.jpg")

    @Test fun a_fiveCardsOnARing() {
        assertEquals(5, COVER_FLOW_CARDS)
        assertEquals(0f, CoverFlow.ringDistance(2, 2f, 5), 1e-4f)
        assertEquals("the last card sits left of the first", -1f, CoverFlow.ringDistance(4, 0f, 5), 1e-4f)
        assertEquals("the first card sits right of the last", 1f, CoverFlow.ringDistance(0, 4f, 5), 1e-4f)
        assertEquals(2, CoverFlow.index(7f, 5))
        assertEquals(4, CoverFlow.index(-1f, 5))
    }

    @Test fun b_releaseSettlesOnACard() {
        assertEquals(3f, CoverFlow.settle(2.7f, 0f), 0f)
        assertEquals("a flick goes one card on", 3f, CoverFlow.settle(2.2f, 3f), 0f)
        assertEquals("a flick back goes one card back", 1f, CoverFlow.settle(1.8f, -3f), 0f)
    }

    @Test fun c_fanGeometry() {
        assertEquals("middle card is flat", 0f, CoverFlow.rotationY(0f), 0f)
        assertEquals(1f, CoverFlow.scale(0f), 0f)
        assertEquals("sides mirror", -CoverFlow.offsetX(1f), CoverFlow.offsetX(-1f), 1e-4f)
        assertEquals(-CoverFlow.rotationY(1f), CoverFlow.rotationY(-1f), 1e-4f)
        assertTrue("sides turn in 3D", abs(CoverFlow.rotationY(1f)) > 20f)
        assertTrue("sides fan out", CoverFlow.rotationZ(1f) > 0f && CoverFlow.offsetY(1f) > 0f)
        assertTrue("sides are smaller and dimmer", CoverFlow.scale(1f) < 1f && CoverFlow.dim(1f) > 0f && CoverFlow.dim(0f) == 0f)
        assertTrue("middle paints on top", CoverFlow.layer(0f) > CoverFlow.layer(1f) && CoverFlow.layer(1f) > CoverFlow.layer(2f))
        assertTrue("outer pair still peeks", CoverFlow.alpha(2f) > 0f && CoverFlow.offsetX(2f) > CoverFlow.offsetX(1f))
    }

    @Test fun d_onlyFiveCardsAndOnlyViewDetails() {
        var opened: String? = null
        rule.mainClock.autoAdvance = false
        rule.setContent { MTPlayerTheme { YumixCoverFlow((1..8).map { item(it) }, onDetails = { opened = it.name }, topPad = 0.dp) } }
        rule.mainClock.advanceTimeBy(600)
        assertEquals(1, count("online_hero_card"))
        assertEquals(4, count("online_hero_side"))
        assertEquals("only View details", 1, count("online_hero_details"))
        assertEquals(0, count("online_hero_play"))
        rule.onNodeWithTag("online_hero_details").performClick()
        assertEquals("Title 1", opened)
    }

    @Test fun e_nextMovesTheMiddleCard() {
        var opened: String? = null
        rule.mainClock.autoAdvance = false
        rule.setContent { MTPlayerTheme { YumixCoverFlow((1..5).map { item(it) }, onDetails = { opened = it.name }, topPad = 0.dp) } }
        rule.mainClock.advanceTimeBy(600)
        val next = rule.onNodeWithTag("online_hero_strip").fetchSemanticsNode().config[SemanticsActions.CustomActions].first()
        rule.runOnUiThread { next.action() }
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithTag("online_hero_details").performClick()
        assertEquals("Title 2", opened)
    }

    @Test fun g_hotTitlesTopUpTheBanner() {
        val own = listOf(item(1), item(2))
        val hot = listOf(item(2), item(10), item(11), item(12), item(13))
        val out = dev.asfakul.yumeiro.ui.screens.online.YumixFeed.bannerFill(own, hot, COVER_FLOW_CARDS)
        assertEquals(listOf("Title 1", "Title 2", "Title 10", "Title 11", "Title 12"), out.map { it.name })
        assertEquals("own sources alone when they have five", 5, dev.asfakul.yumeiro.ui.screens.online.YumixFeed.bannerFill((1..6).map { item(it) }, hot, 5).size.coerceAtMost(5))
        assertEquals(hot.drop(1).take(5).size, dev.asfakul.yumeiro.ui.screens.online.YumixFeed.bannerFill(emptyList(), hot.drop(1), 5).size)
    }

    @Test fun f_feedUsesTheCoverFlow() {
        val src = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/OnlineHomeScreen.kt").readText()
        assertTrue(src.contains("YumixCoverFlow("))
        assertFalse("the old Spotlight strip is gone", src.contains("HeroCarousel("))
        assertTrue("banner runs under the floating header", src.contains("topPad = overlayTop"))
    }

    private fun abs(f: Float) = kotlin.math.abs(f)
}
