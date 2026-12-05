/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.ui.navigation.InnerPage
import dev.asfakul.yumeiro.ui.screens.sites.RedditNav
import dev.asfakul.yumeiro.ui.screens.sites.RedditScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r31c group W (item 17) "Reddit — Search behind a Search icon next to Exit; remove Reddit logo; own bottom nav".
 *  a no Reddit logo; the search field is hidden until its Search icon (right beside Sign in, the door-arrow icon) is
 *    tapped, and closes again with it;
 *  b the page has its own dock (Home, Subreddits) and the app's dock steps aside; Home holds sort, Home / Popular and
 *    the note, Subreddits the saved list.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class GroupR31cRedditTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun click(tag: String) { rule.onNodeWithTag(tag, true).performClick(); rule.waitForIdle() }
    private fun box(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().first().boundsInRoot

    private fun show() {
        dev.asfakul.yumeiro.online.reddit.RedditPrefs.reset(ctx)
        rule.setContent { MTPlayerTheme { RedditScreen(onBack = {}) } }
        rule.waitForIdle()
    }

    @Test fun a_noLogoSearchBehindItsIcon() {
        show()
        assertTrue("Reddit page", has("reddit_screen"))
        assertFalse("no Reddit logo", has("reddit_brand"))
        assertFalse("search hidden at first", has("reddit_search"))
        val s = box("reddit_search_toggle"); val signIn = box("reddit_sign_in")
        assertEquals("Search sits on Sign in's row", s.center.y, signIn.center.y, 2f)
        assertTrue("Search is right next to Sign in (${s.right} vs ${signIn.left})", s.right <= signIn.left + 1f && signIn.left - s.right < 24f)
        click("reddit_search_toggle")
        assertTrue("search opens", has("reddit_search"))
        click("reddit_search_toggle")
        assertFalse("search closes", has("reddit_search"))
    }

    @Test fun b_ownDockHomeAndSubreddits() {
        show()
        assertEquals("one dock", 1, count("mt_bottom_navigation_bar"))
        assertEquals(listOf("reddit_nav_home", "reddit_nav_subs"), RedditNav.tags)
        for (t in RedditNav.tags) assertTrue("link $t", has(t))
        assertTrue("the app's dock steps aside", InnerPage.open.value)
        for (t in listOf("reddit_list", "reddit_src_all", "reddit_src_popular")) assertTrue("Home: $t", has(t))
        assertFalse("r34 item 14: the order waits behind the Search icon", has("reddit_sort_0"))
        assertFalse("subreddits are not on Home", has("reddit_sub_anime"))
        click("reddit_nav_subs")
        assertTrue("Subreddits page", has("reddit_subs_list") && has("reddit_sub_anime"))
        assertFalse("Home content gone", has("reddit_src_all"))
        click("reddit_nav_home")
        assertTrue("back on Home", has("reddit_src_all"))
    }
}
