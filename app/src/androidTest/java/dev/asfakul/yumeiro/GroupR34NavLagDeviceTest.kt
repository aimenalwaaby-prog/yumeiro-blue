/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r34 item 11: page-to-page lag. Real taps on the bar (Yumix → Music, Music → Settings, Reading → Library),
 * each twice (first visit, then again). For every move: the longest main-thread stall from the tap to 2 s after,
 * the main-thread stack while it stalled (our frames only), and the janky-frame share from gfxinfo.
 * Log tag YuR34Nav; R34NAV_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34NavLagDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR34Nav", s)

    @After fun tearDown() { runCatching { NavPrefs.reset(ctx) } }

    private data class Move(val name: String, val lagMs: Long, val jankPct: Double, val where: String)

    private fun ours(st: Array<StackTraceElement>): String =
        st.filter { it.className.startsWith("dev.asfakul.yumeiro") }.take(6)
            .joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }

    private fun move(name: String, tag: String): Move {
        val pkg = ctx.packageName
        FirstRun.shell("dumpsys gfxinfo $pkg reset")
        val watch = MainStallWatch("YuR34Nav", dumpAfterMs = 100)
        var worst = 0L; var where = ""
        watch.onStall = { lag, samples ->
            if (lag > worst) {
                worst = lag
                where = samples.map { ours(it) }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
                    .entries.sortedByDescending { it.value }.take(3).joinToString(" || ") { "${it.value}x ${it.key}" }
            }
        }
        watch.start()
        assertTrue("$tag not on screen", UiLiveness.tap(rule, FirstRun.navTag(rule, tag)))
        UiLiveness.pump(rule, 2_000)
        watch.stop()
        val gfx = FirstRun.shell("dumpsys gfxinfo $pkg")
        val total = TOTAL.find(gfx)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val janky = JANKY.find(gfx)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val m = Move(name, watch.maxLag.get(), if (total > 0) janky * 100 / total else 0.0, where)
        log("R34NAV move=${m.name} lag=${m.lagMs}ms jank=${"%.1f".format(m.jankPct)}% frames=${total.toInt()} where=${m.where}")
        return m
    }

    @Test fun pageMovesDoNotStall() {
        assumeFalse("phone bar (TV rail has its own runs)", Edition.isTv)
        NavPrefs.reset(ctx)
        NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.SETTINGS, true)
        NavPrefs.setShortcut(ctx, NavPrefs.Shortcut.READING, true)
        FirstRun.toTabs(rule)
        UiLiveness.pump(rule, 3_000)
        val moves = ArrayList<Move>()
        repeat(2) { round ->
            moves += move("r$round yumix->music", "nav_tab_music")
            moves += move("r$round music->settings", "nav_shortcut_settings")
            moves += move("r$round settings->yumix", "nav_tab_yumix")
            moves += move("r$round yumix->reading", "nav_shortcut_reading")
            moves += move("r$round reading->library", "nav_tab_library")
            moves += move("r$round library->yumix", "nav_tab_yumix")
        }
        FirstRun.shot("r34nav_end")
        // Budget: a page move may hold the main thread for at most 2 frames' worth of work beyond one long
        // frame on the emulator (software rendering). 250 ms is already a visible hitch.
        val slow = moves.filter { it.lagMs > BUDGET_MS }
        log("R34NAV slow=${slow.map { "${it.name}:${it.lagMs}" }}")
        assertTrue("page moves stalled the main thread: ${slow.joinToString { "${it.name} ${it.lagMs}ms at ${it.where}" }}", slow.isEmpty())
        log("R34NAV_RESULT PASS")
    }

    private companion object {
        const val BUDGET_MS = 250L
        val TOTAL = Regex("Total frames rendered: (\\d+)")
        val JANKY = Regex("Janky frames: (\\d+)")
    }
}
