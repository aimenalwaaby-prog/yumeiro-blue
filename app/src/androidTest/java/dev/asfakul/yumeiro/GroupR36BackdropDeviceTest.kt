/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.theme.BackdropSettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File

/**
 * r36 A3 (issue #74-5): "when we choose any background image a black broad line shows up". A bright photo is set
 * as the backdrop and the real pages are captured (system screenshot, so status and navigation bars count too).
 * A row is "black" when 95 % of its pixels have luma under 28; a run of 6+ such rows is a band. Each page logs
 * `R36_BAND page rows a..b` or `R36_BAND page none`; shots r36_backdrop_<form>_<page>.png. Log tag YuR36Backdrop.
 */
@RunWith(AndroidJUnit4::class)
class GroupR36BackdropDeviceTest {
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(HangDumpRule()).around(StartupPermissionsRule()).around(rule)
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val form get() = if (ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) "tv" else "phone"
    private fun log(s: String) = Log.i("YuR36Backdrop", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    @After fun tidy() { runCatching { BackdropSettings.removePhoto(ctx) } }

    /** A bright, soft 1600 × 1200 picture (warm sky gradient), like a typical wallpaper photo. */
    private fun brightPhoto(): Uri {
        val b = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        Canvas(b).drawRect(0f, 0f, 1600f, 1200f, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, 1200f, Color.rgb(250, 210, 150), Color.rgb(120, 180, 240), Shader.TileMode.CLAMP)
        })
        val f = File(ctx.cacheDir, "r36_bright.jpg")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return Uri.fromFile(f)
    }

    /** Black bands (start..end rows) in a system screenshot. */
    private fun bands(bmp: Bitmap, masks: List<android.graphics.Rect> = emptyList()): List<IntRange> {
        val w = bmp.width; val row = IntArray(w); val out = ArrayList<IntRange>(); var start = -1
        for (y in 0 until bmp.height) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            // Poster pixels are content, not the backdrop; only the rest of the row counts.
            val here = masks.filter { y >= it.top && y < it.bottom }
            val open = (0 until w).filter { x -> here.none { x >= it.left && x < it.right } }
            val dark = open.count { x -> val p = row[x]; (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000 < 28 }
            val black = open.size >= w * 0.05 && dark >= open.size * 0.95
            if (black && start < 0) start = y
            if (!black && start >= 0) { if (y - start >= 6) out += start until y; start = -1 }
        }
        if (start >= 0 && bmp.height - start >= 6) out += start until bmp.height
        return out
    }

    private fun capture(page: String): List<IntRange> {
        Thread.sleep(1_500); rule.waitForIdle()
        val bmp = inst.uiAutomation.takeScreenshot() ?: return emptyList<IntRange>().also { log("R36_BAND $page no-screenshot") }
        FirstRun.shot("r36_backdrop_${form}_$page")
        // Device run 47537981497: a black poster (Internet Archive logo) across the cover flow read as a band. The
        // cover-flow cards are content, not the backdrop, so their pixels are masked; the backdrop around them counts.
        val masks = listOf("online_hero_card", "online_hero_side").flatMap { tag ->
            runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().map { n ->
                val r = n.boundsInWindow; android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()) } }.getOrDefault(emptyList())
        }
        if (masks.isNotEmpty()) log("R36_MASK $page ${masks.size} cards")
        val b = bands(bmp, masks)
        log("R36_BAND $page ${bmp.width}x${bmp.height} " + if (b.isEmpty()) "none" else b.joinToString { "rows ${it.first}..${it.last}" })
        return b
    }

    @Test fun aPhotoBackdropHasNoBlackBand() = runBlocking {
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        BackdropSettings.init(ctx)
        val err = BackdropSettings.importPhoto(ctx, brightPhoto())
        log("R36_IMPORT ${err ?: "OK"} style=${BackdropSettings.style.value}")
        assertTrue("import: $err", err == null)
        val found = LinkedHashMap<String, List<IntRange>>()
        found["start"] = capture("start")
        for (tab in listOf("nav_tab_yumix", "nav_tab_music", "nav_tab_library")) {
            // TV shows the side rail instead of the bottom bar; its items carry a "tv_" prefix.
            val t = listOf(tab, "tv_$tab").firstOrNull { has(it) }
            if (t == null) { log("R36_BAND $tab not-in-bar"); continue }
            runCatching { rule.onAllNodesWithTag(t, true).onFirst().performClick() }
            found[tab.removePrefix("nav_tab_")] = capture(tab.removePrefix("nav_tab_"))
        }
        val settings = listOf("topbar_settings_action", "tv_nav_settings").firstOrNull { has(it) }
        if (settings != null) {
            runCatching { rule.onAllNodesWithTag(settings, true).onFirst().performClick() }
            found["settings"] = capture("settings")
        }
        val bad = found.filterValues { it.isNotEmpty() }
        log("R36_RESULT pages=${found.size} withBand=${bad.keys}")
        assertTrue("black band with a photo backdrop on ${bad.map { "${it.key}: ${it.value}" }}", bad.isEmpty())
    }
}
