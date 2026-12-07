/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 26: three "Aniketo" extensions from different repositories were three loose rows ("Aniketo",
 * "Aniketo · Repo B", "Aniketo · 2"). "Show videos from" now shows one Aniketo entry that opens to every installed
 * copy, each with its provider name and the repository it came from.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class SameNameExtensionsTest {
    @get:Rule val rule = createComposeRule()

    private val names = listOf("Aniketo", "HDHub", "Aniketo · Repo B", "Aniketo · 2", "Movies · Plus")
    private val origins = mapOf(
        "Aniketo" to repoOrigin("https://raw.githubusercontent.com/alpha/cs-repo/builds/repo.json"),
        "Aniketo · Repo B" to repoOrigin("https://github.com/beta/extensions"),
        "Aniketo · 2" to repoOrigin("https://cdn.jsdelivr.net/gh/gamma/repo@main/plugins.json"),
    )

    @Test fun namesFoldByTheirInstalledName() {
        assertEquals("Aniketo", sameNameBase("Aniketo · Repo B", names))
        assertEquals("Aniketo", sameNameBase("Aniketo · 2", names))
        assertEquals("a real name with a dot stays itself", "Movies · Plus", sameNameBase("Movies · Plus", names))
        val g = sameNameGroups(names, names)
        assertEquals(listOf("Aniketo", "HDHub", "Movies · Plus"), g.map { it.base })
        assertEquals(listOf("Aniketo", "Aniketo · Repo B", "Aniketo · 2"), g.first().members)
        assertEquals("GitHub · alpha/cs-repo", origins["Aniketo"])
        assertEquals("GitHub · beta/extensions", origins["Aniketo · Repo B"])
        assertEquals("GitHub · gamma/repo", origins["Aniketo · 2"])
        assertEquals("GitLab · team/x", repoOrigin("https://gitlab.com/team/x/-/raw/main/r.json"))
        assertEquals("example.org", repoOrigin("https://example.org/repo.json"))
        assertNull(repoOrigin(" "))
    }

    @Test fun oneEntryOpensToEveryCopy() {
        var picked: String? = "none"
        rule.setContent {
            MTPlayerTheme {
                SourceFilterSheet(
                    names = names, selected = null, status = { SourceStatus.Ready(5) },
                    onPick = { picked = it }, onDismiss = {}, origin = origins::get,
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("online_filter_group_Aniketo").assertIsDisplayed()
        assertEquals("folded until opened", 0, rule.onAllNodesWithTag("online_filter_member_Aniketo · 2").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("3 installed · from different repositories", useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("online_filter_HDHub").assertIsDisplayed()
        rule.onNodeWithTag("online_filter_group_Aniketo").performClick()
        rule.waitForIdle()
        listOf("Aniketo", "Aniketo · Repo B", "Aniketo · 2").forEach { rule.onNodeWithTag("online_filter_member_$it").assertIsDisplayed() }
        assertTrue(rule.onAllNodesWithText("GitHub · beta/extensions", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("online_filter_Aniketo · Repo B").performClick()
        rule.waitForIdle()
        assertEquals("Aniketo · Repo B", picked)
    }
}
