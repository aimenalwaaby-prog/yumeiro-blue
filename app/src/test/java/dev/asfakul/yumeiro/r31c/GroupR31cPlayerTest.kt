/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.asfakul.yumeiro.ui.icons.HugeIcons
import dev.asfakul.yumeiro.ui.screens.online.DetailDropdown
import dev.asfakul.yumeiro.ui.screens.online.PillTab
import dev.asfakul.yumeiro.ui.screens.watch.WatchMoreMenu
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * r31c group Q (items 7 and 8): the watch page's tab row is one even row (pills, the Like icon and the three-dot
 * More all 48 dp), Rate is a Like icon, the extension · S/E line and the name sit inside Details, the Season / Audio
 * dropdowns are redesigned (icon, 52 dp, a tick on the current pick), and a "More like this" title opens at its top.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class GroupR31cPlayerTest {
    @get:Rule val rule = createComposeRule()
    private fun src(path: String) = File("src/main/java/dev/asfakul/yumeiro/$path").readText()

    @Test fun a_likeIsARoundIconTab() {
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { PillTab("Like", false, "q_like", icon = HugeIcons.ThumbsUp) {} } } }
        val b = rule.onNodeWithTag("q_like", true).getUnclippedBoundsInRoot()
        assertEquals("48 dp wide", 48f, b.width.value, 0.5f)
        assertEquals("48 dp tall", 48f, b.height.value, 0.5f)
        assertEquals("read as Like", 1, rule.onAllNodes(hasTestTag("q_like") and hasContentDescription("Like"), useUnmergedTree = false).fetchSemanticsNodes().size)
        assertEquals("an icon, no word", 0, rule.onAllNodesWithText("Like", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun b_pillsAndMoreAreOneHeight() {
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Row {
                        PillTab("Details", true, "q_details") {}
                        WatchMoreMenu(onPrevious = null, onNext = null, tag = "q_more")
                    }
                }
            }
        }
        val pill = rule.onNodeWithTag("q_details", true).getUnclippedBoundsInRoot()
        val more = rule.onNodeWithTag("q_more", true).getUnclippedBoundsInRoot()
        assertEquals("text pill 48 dp", 48f, pill.height.value, 0.5f)
        assertEquals("More 48 dp (its drawn circle, no hidden margin)", 48f, more.height.value, 0.5f)
        assertEquals("More is round", more.height.value, more.width.value, 0.5f)
    }

    @Test fun c_dropdownRedesign() {
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxSize()) {
                    DetailDropdown("Season", "Season 1", listOf("Season 1", "Season 2"), 0, "q_season", Modifier.width(200.dp), icon = HugeIcons.Calendar03) {}
                }
            }
        }
        val b = rule.onNodeWithTag("q_season", true).getUnclippedBoundsInRoot()
        assertTrue("52 dp tall · ${b.height}", b.height.value >= 51.5f)
        assertEquals("leading icon", 1, rule.onAllNodesWithTag("q_season_icon", true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("q_season", true).performClick()
        rule.waitForIdle()
        assertEquals("both seasons listed", 2, rule.onAllNodesWithTag("q_season_option", true).fetchSemanticsNodes().size)
        assertEquals("only the current pick is ticked", 1, rule.onAllNodesWithTag("q_season_tick", true).fetchSemanticsNodes().size)
    }

    @Test fun d_titleUnderDetailsAndRateIsLike() {
        val s = src("ui/screens/online/OnlinePlayerUi.kt")
        val details = s.indexOf("if (tab == WatchTab.DETAILS) {")
        val title = s.indexOf("item(key = \"title\") {\n            val ep = state.episode")
        val tabs = s.indexOf("item(key = \"tabs\")")
        assertTrue("the tabs come first, the title block inside Details · tabs=$tabs details=$details title=$title", tabs in 0 until details && title > details)
        // r32 item 20: the Like segment of the full-width bar (icon + the word, GroupR32PlayerBarTest).
        assertTrue("the Rate tab is the Like icon", "tr(R.string.watch_like, \"Like\")" in s && "HugeIcons.ThumbsUp" in s)
        assertTrue("no weight push before the More", "Modifier.weight(1f).horizontalScroll(rememberScrollState())" !in s)
        val en = File("src/main/res/values/strings.xml").readText()
        assertTrue("Like string", "name=\"watch_like\">Like<" in en)
    }

    @Test fun e_moreLikeThisOpensAtTheTop() {
        val s = src("ui/screens/online/OnlineDetailScreen.kt")
        // The single-top entry keeps its id, so the saved scroll must be keyed by the title, not only by the inputs.
        assertTrue("the title page list belongs to the title", "saver = androidx.compose.foundation.lazy.LazyListState.Saver, key = \"online_detail_list|\${d.api}|\${d.url}\")" in s)
        assertTrue("the list uses it", Regex("""testTag\("online_detail_list"\)[\s\S]{0,300}?, state = listState""").containsMatchIn(s))
    }
}
