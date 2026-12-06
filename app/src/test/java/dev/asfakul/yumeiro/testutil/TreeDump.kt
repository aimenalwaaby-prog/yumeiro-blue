/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.testutil

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.isRoot

/** Prints every test tag and text on screen (a failed wait then says what the screen showed). */
object TreeDump {
    fun print(rule: ComposeTestRule, why: String) {
        val out = StringBuilder("TREE-DUMP ($why):\n")
        runCatching {
            rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEachIndexed { i, root ->
                out.append("root $i\n")
                fun walk(n: androidx.compose.ui.semantics.SemanticsNode, d: Int) {
                    if (d > 60) return
                    val tag = n.config.getOrNull(SemanticsProperties.TestTag)
                    val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("|") { it.text }
                    if (tag != null || text != null) out.append("  ".repeat(minOf(d, 20))).append(tag ?: "-").append(" ").append(text?.take(60) ?: "").append('\n')
                    n.children.forEach { walk(it, d + 1) }
                }
                walk(root, 0)
            }
        }.onFailure { out.append("dump failed: ").append(it) }
        println(out.toString().take(20_000))
    }

    fun <T> onFail(rule: ComposeTestRule, why: String, block: () -> T): T =
        try { block() } catch (t: Throwable) { print(rule, why); throw t }
}
