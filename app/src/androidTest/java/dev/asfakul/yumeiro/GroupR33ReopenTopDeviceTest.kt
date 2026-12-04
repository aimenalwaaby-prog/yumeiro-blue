/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.components.ScrollMemory
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r33b (owner, 4 Dec): "When the app is closed from recents and opened again, it opens on the Continue watching
 * section, not at the very top." Log tag YuR33Top.
 *  The list rule itself (sections arriving above Continue watching) is GroupR33StayTopDeviceTest.
 *  b the real app: Yumix scrolled down, the task is replaced by a new one (what a launcher start does after the app
 *    was swiped away from recents while its process lived on), and Yumix opens at the very top.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR33ReopenTopDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_top_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private fun yumixScroll(): Float? = runCatching {
        rule.onAllNodesWithTag("online_home_list", true).fetchSemanticsNodes().last().config[SemanticsProperties.VerticalScrollAxisRange].value()
    }.getOrNull()

    private fun toYumix() {
        FirstRun.toTabs(rule); rule.waitForIdle()
        FirstRun.clickTag(rule, "nav_tab_yumix"); rule.waitForIdle()
        runCatching { rule.waitUntil(20_000) { has("yumix_needs_yumeiro") || has("online_hero") || has("online_home_list") } }
        if (has("yumix_needs_yumeiro")) FirstRun.clickTag(rule, "yumix_needs_yumeiro_primary")
        wait("the Yumix feed", 180_000) { has("online_home_list") && has("online_hero") }
    }

    @Test fun b_reopenedAppStartsYumixAtTheTop() {
        toYumix()
        SystemClock.sleep(2_000); rule.waitForIdle()
        rule.onAllNodesWithTag("online_home_list", true)[0].performScrollToIndex(6)
        rule.waitForIdle(); SystemClock.sleep(1_500); rule.waitForIdle()
        val before = yumixScroll()
        Log.i("YuR33Top", "R33TOP left Yumix at scroll=$before")
        assertTrue("Yumix was scrolled down before the restart: $before", (before ?: 0f) > 0f)
        // A new task in the same process: the launcher start after a swipe from recents.
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        SystemClock.sleep(3_000); rule.waitForIdle()
        toYumix()
        // Sections keep arriving for a few seconds (hero, cards, Continue watching): it must stay at the top.
        val samples = (1..6).map { SystemClock.sleep(1_000); rule.waitForIdle(); yumixScroll() }
        val ok = samples.all { it == 0f }
        FirstRun.shot("r33_top_b_reopened")
        Log.i("YuR33Top", "R33TOP_RESULT_B ${if (ok) "PASS" else "FAIL"} before=$before after=$samples")
        assertTrue("Yumix opens at the very top after a fresh start: before=$before after=$samples", ok)
    }
}
