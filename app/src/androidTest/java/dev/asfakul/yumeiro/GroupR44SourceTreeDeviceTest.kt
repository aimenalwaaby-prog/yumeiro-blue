/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.screens.watch.WatchServer
import dev.asfakul.yumeiro.ui.screens.watch.WatchServerBox
import dev.asfakul.yumeiro.ui.screens.watch.WatchServerRow
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r44 N6 on a phone / TV emulator: a title opened from "TamilBlasters" whose playing source comes from another
 * extension. Inside the Dub group: TamilBlasters first (no source of its own), then each extension as its own
 * dropdown; the one playing is lit and open; tapping another source plays it. Log tag YuR44Src; "GR44_SOURCES PASS".
 */
@RunWith(AndroidJUnit4::class)
class GroupR44SourceTreeDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuR44Src", s)

    @Test fun extensionsNestUnderTheGroupOriginFirst() {
        rule.setContent {
            MTPlayerTheme {
                var playing by remember { mutableIntStateOf(1) }
                val list = listOf("Alpha" to "Other One", "Beta" to "Other Two", "Gamma" to "Other One")
                Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    WatchServerBox("Episode 1", "hint", listOf(WatchServerRow("Dub", Icons.Default.Mic,
                        list.mapIndexed { i, (n, e) -> WatchServer(n, i == playing, "src_$n", extension = e) { playing = i } }, origin = "TamilBlasters")))
                }
            }
        }
        rule.waitForIdle()
        val names = rule.onAllNodesWithTag("watch_ext_name", true).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString() }
        val origin = rule.onAllNodesWithTag("watch_ext_group_origin", true).fetchSemanticsNodes().size
        fun lit(ext: String) = rule.onAllNodes(hasTestTag("watch_ext_header") and androidx.compose.ui.test.hasAnyDescendant(hasText(ext)), true).fetchSemanticsNodes()
            .firstOrNull()?.config?.getOrElse(SemanticsProperties.StateDescription) { "" }.orEmpty()
        val betaShown = rule.onAllNodesWithTag("src_Beta", true).fetchSemanticsNodes().isNotEmpty()
        val litTwo = lit("Other Two")
        // Open "Other One" and play Gamma there.
        rule.onAllNodes(hasTestTag("watch_ext_header") and androidx.compose.ui.test.hasAnyDescendant(hasText("Other One")), true)[0].performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("src_Gamma", true)[0].performClick(); rule.waitForIdle()
        val litOne = lit("Other One")
        FirstRun.shot("gr44_source_tree")
        val line = "names=$names origin=$origin betaShown=$betaShown litTwo='$litTwo' litOneAfter='$litOne'"
        log(line)
        val pass = names == listOf("TamilBlasters", "Other One", "Other Two") && origin == 1 && betaShown && litTwo.contains("Playing") && litOne.contains("Playing")
        log("GR44_SOURCES ${if (pass) "PASS" else "FAIL"} $line")
        assertTrue(line, pass)
    }
}
