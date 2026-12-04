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

    /** Our own frame (or a Compose / framework frame) nearest the top of a main-thread stack. */
    private fun top(st: Array<StackTraceElement>): String {
        val mine = st.firstOrNull { it.className.startsWith("dev.asfakul.yumeiro") && !it.className.contains("ExtensionGuard") }
        val head = st.take(2).joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
        return if (mine != null) "${mine.className.substringAfterLast('.')}.${mine.methodName}:${mine.lineNumber} | $head" else head
    }

    private fun move(name: String, tag: String): Move {
        val pkg = ctx.packageName
        FirstRun.shell("dumpsys gfxinfo $pkg reset")
        val watch = MainStallWatch("YuR34Nav", dumpAfterMs = 100)
        // Sampling profile: the main thread's stack every 20 ms for the whole move.
        val main = android.os.Looper.getMainLooper().thread
        val hist = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        val sampler = Thread {
            while (sampling.get()) { runCatching { hist.merge(top(main.stackTrace), 1, Int::plus) }; android.os.SystemClock.sleep(20) }
        }.apply { isDaemon = true }
        // Frame gaps from the Choreographer.
        val gaps = java.util.Collections.synchronizedList(ArrayList<Long>())
        var lastFrame = 0L
        val framing = java.util.concurrent.atomic.AtomicBoolean(true)
        val cb = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(t: Long) {
                if (lastFrame != 0L) gaps += (t - lastFrame) / 1_000_000
                lastFrame = t
                if (framing.get()) android.view.Choreographer.getInstance().postFrameCallback(this)
            }
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { android.view.Choreographer.getInstance().postFrameCallback(cb) }
        watch.start(); sampler.start()
        val t0 = android.os.SystemClock.uptimeMillis()
        assertTrue("$tag not on screen", UiLiveness.tap(rule, FirstRun.navTag(rule, tag)))
        UiLiveness.pump(rule, 2_000)
        watch.stop(); sampling.set(false); framing.set(false)
        val gfx = FirstRun.shell("dumpsys gfxinfo $pkg")
        val total = TOTAL.find(gfx)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val janky = JANKY.find(gfx)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val n = hist.values.sum().coerceAtLeast(1)
        val where = hist.entries.sortedByDescending { it.value }.take(8).joinToString(" || ") { "${it.value * 100 / n}% ${it.key}" }
        val g = synchronized(gaps) { gaps.toList() }
        val m = Move(name, watch.maxLag.get(), if (total > 0) janky * 100 / total else 0.0, where)
        log("R34NAV move=${m.name} lag=${m.lagMs}ms jank=${"%.1f".format(m.jankPct)}% frames=${total.toInt()} " +
            "gaps(n=${g.size} max=${g.maxOrNull()} over50=${g.count { it > 50 }} first10=${g.take(10)}) took=${android.os.SystemClock.uptimeMillis() - t0}")
        log("R34NAV prof ${m.name}: $where")
        return m
    }

    @Test fun pageMovesDoNotStall() {
        assumeFalse("phone bar (TV rail has its own runs)", Edition.isTv)
        NavPrefs.reset(ctx)
        FirstRun.toTabs(rule)
        UiLiveness.pump(rule, 3_000)
        val moves = ArrayList<Move>()
        repeat(2) { round ->
            moves += move("r$round yumix->music", "nav_tab_music")
            moves += move("r$round music->settings", "nav_tab_settings")
            moves += move("r$round settings->yumix", "nav_tab_yumix")
            moves += move("r$round yumix->reading", "nav_tab_reading")
            moves += move("r$round reading->library", "nav_tab_library")
            moves += move("r$round library->yumix", "nav_tab_yumix")
        }
        // A/B (diagnostic, logged only): the same moves with the chrome's backdrop blur off, to show how much of
        // a move's cost is the blur itself.
        rule.runOnUiThread { dev.asfakul.yumeiro.ui.theme.LiquidGlass.testBlurOff.value = true }
        UiLiveness.pump(rule, 1_000)
        val noBlur = ArrayList<Move>()
        try {
            noBlur += move("nb yumix->music", "nav_tab_music")
            noBlur += move("nb music->settings", "nav_tab_settings")
            noBlur += move("nb settings->yumix", "nav_tab_yumix")
            noBlur += move("nb yumix->reading", "nav_tab_reading")
            noBlur += move("nb reading->library", "nav_tab_library")
            noBlur += move("nb library->yumix", "nav_tab_yumix")
        } finally {
            rule.runOnUiThread { dev.asfakul.yumeiro.ui.theme.LiquidGlass.testBlurOff.value = false }
        }
        log("R34NAV_AB blurOn(r1)=${moves.filter { it.name.startsWith("r1") }.map { it.lagMs }} blurOff=${noBlur.map { it.lagMs }}")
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
