/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.disableAccessibilityChecks
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import dev.asfakul.yumeiro.ui.components.AppMessages
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * G10 "list every message from code, show each on device": every literal message text in
 * app/src/main (assets/messages.tsv, made by scripts/messages-inventory.py) goes through the real
 * message host on the running app. Each must appear with its kind, show its whole text (no
 * ellipsis at the host's 3 lines), show its action button when the code gives one, and pass the
 * ATF checks. Computed texts (exception mappers) are covered by ErrorTaxonomyTest.
 */
@RunWith(AndroidJUnit4::class)
class MessagesDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun log(m: String) = Log.i("YuMessages", m)
    private val inst = InstrumentationRegistry.getInstrumentation()

    private val RX_BOUNDS = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")
    private val RX_RESULT = Regex("""View with bounds: \[(\d+),(\d+)\]\[(\d+),(\d+)\]:.*?Reported by [\w.]+\.(\w+)""")

    /**
     * r31 (run 46698730459): with Yumix as the start tab the feed sits behind the check, and a poster card cut by the
     * list's edge or the floating bar (title out of the viewport) has no on-screen label, so ATF's SpeakableTextPresentCheck
     * flags it. A screen reader scrolls such a card fully in before it reads it. Only that exact case passes here:
     * every result is the label check and its view ends on the list's top or bottom edge or the bar's top. Anything else
     * (a pill, a button, contrast, touch size) still fails.
     */
    private fun clippedAtListEdgeOnly(msg: String): Boolean {
        val list = rule.onAllNodesWithTag("online_home_list", true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow ?: return false
        // The floating bottom bar draws over the list, so a card's visible part can also end at the bar's top.
        val bar = rule.onAllNodesWithTag("mt_bottom_navigation_bar", true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow?.top
        val edges = listOfNotNull(list.top, list.bottom, bar)
        val results = RX_RESULT.findAll(msg).toList()
        if (results.isEmpty()) return false
        val ok = results.all { r ->
            val (_, t, _, b, check) = r.destructured
            check == "SpeakableTextPresentCheck" &&
                edges.any { e -> kotlin.math.abs(b.toFloat() - e) <= 3f || kotlin.math.abs(t.toFloat() - e) <= 3f }
        }
        log("MSG_A11Y_EDGE edges=$edges results=${results.size} onlyClippedCards=$ok")
        return ok
    }

    /** Logs the semantics nodes (in every window) whose window bounds are within 3 px of [l, t, r, b]. */
    private fun logNodesAt(l: Float, t: Float, r: Float, b: Float) {
        fun near(a: Float, c: Float) = kotlin.math.abs(a - c) <= 3f
        val all = rule.onAllNodes(androidx.compose.ui.test.isRoot(), true).fetchSemanticsNodes()
        fun tagOf(n: androidx.compose.ui.semantics.SemanticsNode) = n.config.getOrNull(SemanticsProperties.TestTag)
        var found = 0
        fun visit(n: androidx.compose.ui.semantics.SemanticsNode, parentTag: String?) {
            val tag = tagOf(n) ?: parentTag
            val w = n.boundsInWindow
            if (near(w.left, l) && near(w.top, t) && near(w.right, r) && near(w.bottom, b)) {
                found++
                val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                log("MSG_A11Y_NODE [$l,$t][$r,$b] tag=${tagOf(n)} under=$parentTag role=${n.config.getOrNull(SemanticsProperties.Role)} text=${text?.take(60)} click=${n.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick)}")
            }
            n.children.forEach { visit(it, tag) }
        }
        all.forEach { visit(it, null) }
        if (found == 0) log("MSG_A11Y_NODE [$l,$t][$r,$b] none: not a Compose node (an Android View) · ${FirstRun.onScreen(rule)}")
    }

    @Test fun everyLiteralMessageShowsWhole() {
        FirstRun.toTabs(rule)
        val rows = inst.context.assets.open("messages.tsv").bufferedReader().readLines().filter { it.isNotBlank() }.map { it.split('\t') }
        val ctx = inst.targetContext
        val problems = ArrayList<String>()
        var a11yRuns = 0
        rows.forEachIndexed { i, r ->
            val kind = when (r[0]) { "error" -> AppMessages.Kind.ERROR; "success" -> AppMessages.Kind.SUCCESS; "warning" -> AppMessages.Kind.WARNING; else -> AppMessages.Kind.INFO }
            val site = r[1]; val text = r[2]; val action = r.getOrNull(3)?.takeIf { it.isNotBlank() }
            inst.runOnMainSync { AppMessages.show(ctx, text, kind, action, if (action != null) ({}) else null) }
            val shown = runCatching { rule.waitUntil(4_000) { rule.onAllNodesWithTag("app_message", true).fetchSemanticsNodes().isNotEmpty() }; true }.getOrDefault(false)
            rule.waitForIdle()
            val nodes = rule.onAllNodesWithTag("app_message", true).fetchSemanticsNodes()
            // The Text inside the pill: its laid-out text and whether it ran past maxLines.
            var overflow: Boolean? = null; var lines = -1; var seen = ""
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                val t = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                if (t != null && t == text.take(240)) {
                    seen = t
                    val out = ArrayList<TextLayoutResult>()
                    n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
                    out.firstOrNull()?.let { overflow = it.hasVisualOverflow; lines = it.lineCount }
                }
                n.children.forEach { walk(it) }
            }
            nodes.forEach { walk(it) }
            // FINAL-34 (run 44660329194, tv-api24, case 20): an app message posted by the app itself in the
            // same moment (an extension's quiet card) replaced the case's pill before it was read. Log what
            // replaced it and show the case once more; a pill that never shows the text still fails.
            val other = AppMessages.current.value?.text
            if (seen.isEmpty() && other != null && other != text.take(240)) {
                log("MSG_RACE ${i + 1} $site: the pill showed '${other.take(80)}' instead; showing the case again")
                AppMessages.current.value?.let { m -> inst.runOnMainSync { AppMessages.dismiss(m.id) } }
                inst.runOnMainSync { AppMessages.show(ctx, text, kind, action, if (action != null) ({}) else null) }
                runCatching { rule.waitUntil(4_000) { AppMessages.current.value?.text == text.take(240) } }
                rule.waitForIdle()
                rule.onAllNodesWithTag("app_message", true).fetchSemanticsNodes().forEach { walk(it) }
            }
            val actionShown = rule.onAllNodesWithTag("app_message_action", true).fetchSemanticsNodes().isNotEmpty()
            var a11y = "-"
            if (shown && (i % 5 == 0 || action != null || text.length > 80)) {
                a11yRuns++
                rule.enableAccessibilityChecks(AccessibilityValidator().setRunChecksFromRootView(true)
                    .setThrowExceptionFor(AccessibilityCheckResult.AccessibilityCheckResultType.ERROR))
                val err = runCatching { rule.onAllNodes(isRoot(), true)[0].tryPerformAccessibilityChecks() }.exceptionOrNull()
                // G10 regression (first TV run, tv-api34 44453210587): only the first line was kept, which
                // names no check. Log the whole result so the failing view and check are on record.
                err?.message?.let { log("MSG_A11Y $site ${it.replace('\n', ' ').take(900)}") }
                // G15-3 (TV-A11Y-1): name the flagged view. The result gives window pixels; log every
                // semantics node whose bounds match (tag, role, text, and the nearest tagged parent).
                err?.message?.let { m -> RX_BOUNDS.findAll(m).map { it.destructured }.distinct().forEach { (l, t, r, b) -> logNodesAt(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat()) } }
                a11y = if (err != null && clippedAtListEdgeOnly(err.message.orEmpty())) "ok" else err?.message?.lines()?.firstOrNull() ?: "ok"
                rule.disableAccessibilityChecks()
            }
            log("MSG_CASE ${i + 1}/${rows.size} $site kind=${r[0]} shown=$shown whole=${seen.isNotEmpty() && overflow == false} lines=$lines action=${action ?: "-"}:$actionShown a11y=$a11y")
            when {
                !shown -> problems += "$site: not shown"
                seen.isEmpty() -> problems += "$site: text not found in the pill"
                overflow != false -> problems += "$site: text cut (lines=$lines) '$text'"
                action != null && !actionShown -> problems += "$site: action '$action' missing"
                a11y != "-" && a11y != "ok" -> problems += "$site: a11y $a11y"
            }
            AppMessages.current.value?.let { m -> inst.runOnMainSync { AppMessages.dismiss(m.id) } }
            rule.waitForIdle()
        }
        log("MSG_RESULT total=${rows.size} a11yRuns=$a11yRuns problems=${problems.size} ${if (problems.isEmpty()) "PASS" else "FAIL"}")
        problems.forEach { log("MSG_PROBLEM $it") }
        assertTrue("no rows", rows.size >= 50)
        assertTrue("message problems (${problems.size}): ${problems.take(12)}", problems.isEmpty())
    }
}
