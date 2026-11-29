/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage

/**
 * Semantics read on the main thread only. Compose test finders match nodes on the test thread; on a screen whose
 * semantics change all the time (a feed loading pictures) that computed a node's semantics there while the main
 * thread did too, and Compose threw "Detected multithreaded access to SnapshotStateObserver" (Reddit runs
 * 46238104837, 46243023202 api36). Polling loops use these instead.
 */
object UiSemantics {
    private fun roots(): List<RootForTest> {
        val out = ArrayList<RootForTest>()
        fun walk(v: View) { if (v is RootForTest) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        val acts: Collection<Activity> = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
        acts.forEach { walk(it.window.decorView) }
        return out
    }

    private fun <T> onMain(block: () -> T): T {
        var out: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { out = runCatching(block) }
        return out!!.getOrThrow()
    }

    private fun nodes(): List<SemanticsNode> = roots().flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }

    private fun SemanticsNode.tag() = config.getOrNull(SemanticsProperties.TestTag)

    fun has(tag: String): Boolean = runCatching { onMain { nodes().any { it.tag() == tag } } }.getOrDefault(false)

    fun stateDescription(tag: String): String? = runCatching { onMain { nodes().firstOrNull { it.tag() == tag }?.config?.getOrNull(SemanticsProperties.StateDescription) } }.getOrNull()

    /** Scrolls the lazy list tagged [tag] to [index] through its own semantics action; false when it has none. */
    fun scrollToIndex(tag: String, index: Int): Boolean = runCatching {
        onMain { nodes().firstOrNull { it.tag() == tag }?.config?.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(index) ?: false }
    }.getOrDefault(false)

    /** The OnClick action of the node tagged [tag] (a remote's OK on TV, a tap's result on a phone). */
    fun click(tag: String): Boolean = runCatching {
        onMain { nodes().firstOrNull { it.tag() == tag }?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() ?: false }
    }.getOrDefault(false)
}
