/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r31c group U (item 14) "Reading — Manga page by default, Novel when picked; remove "Browse yourself" from both".
 *  a an old stored pick (Novels) no longer wins: Reading opens on Manga; Novels shows when picked, and a fresh visit is
 *    Manga again;
 *  b neither tab has the "Your shelf · Browse" card nor a Browse link.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class GroupR31cReadingTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun shows(t: String) = rule.onAllNodesWithText(t, substring = false, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun selected(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrElse(SemanticsProperties.Selected) { false } == true
    private fun click(tag: String) { rule.onNodeWithTag(tag, true).performClick(); rule.waitForIdle() }
    private var visit by mutableStateOf(true)

    private fun show() {
        ctx.getSharedPreferences("reading_page", 0).edit().putString("tab", "novels").commit()
        rule.setContent { MTPlayerTheme { if (visit) ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        rule.waitForIdle()
    }

    @Test fun a_mangaFirstNovelsWhenPicked() {
        show()
        assertTrue("Reading opens on Manga", selected("reading_tab_manga") && has("reading_library"))
        click("reading_tab_novels")
        assertTrue("Novels when picked", selected("reading_tab_novels") && has("reading_novels"))
        visit = false; rule.waitForIdle(); visit = true; rule.waitForIdle()
        assertTrue("a new visit is Manga again", selected("reading_tab_manga") && has("reading_library"))
    }

    @Test fun b_noBrowseCardOnEitherTab() {
        show()
        for (t in listOf("lib_reading_hero", "lib_browse_manga")) assertFalse("Manga still has $t", has(t))
        assertFalse("Manga: Your shelf card", shows("Your shelf") || shows("Browse manga") || shows("Browse"))
        click("reading_tab_novels")
        for (t in listOf("lib_novel_hero", "lib_browse_novels")) assertFalse("Novels still has $t", has(t))
        assertFalse("Novels: Your shelf card", shows("Your shelf") || shows("Browse novels") || shows("Browse"))
    }
}
