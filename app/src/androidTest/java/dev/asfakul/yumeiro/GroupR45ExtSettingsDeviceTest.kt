/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import dev.asfakul.yumeiro.ui.components.AppMessages
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r45 (owner message 18): installed extensions show a Settings button, but for some (Eclipsia, NetMirror by Eclipsia)
 * nothing appears when it is pressed. This installs the real extensions, presses Settings the way the button does and
 * checks a window of theirs is on screen and visible (not hidden, not zero-sized, not see-through).
 */
@RunWith(AndroidJUnit4::class)
class GroupR45ExtSettingsDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR45Ext", s)

    @Before fun setUp() {
        FirstRun.toTabs(rule)
        runBlocking {
            withTimeout(240_000) {
                ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
                val items = ExtensionSources.all(ctx, force = true).items
                for (name in WANT) {
                    if (ExtensionManager.state.value.installed.any { it.internalName == name && it.sourceUrl.contains("eclipsia") }) continue
                    val remote = items.firstOrNull { it.internalName == name && it.url.contains("eclipsia") }
                    if (remote == null) { log("not listed: $name"); continue }
                    runCatching { ExtensionManager.install(ctx, remote, ExtensionReview.Mode.AUTO) }
                        .onSuccess { log("installed $name v${it.version}") }.onFailure { log("install $name failed: $it") }
                }
            }
        }
    }

    private fun roots(): List<View> = android.view.inspector.WindowInspector.getGlobalWindowViews()

    private fun texts(v: View, out: MutableList<String> = ArrayList(), depth: Int = 0): MutableList<String> {
        if (out.size > 12 || depth > 30) return out
        if (v is TextView) v.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it.take(40) }
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out, depth + 1)
        return out
    }

    private fun describe(v: View): String {
        val lp = v.layoutParams as? WindowManager.LayoutParams
        return "${v.javaClass.simpleName} attached=${v.isAttachedToWindow} shown=${v.isShown} ${v.width}x${v.height} " +
            "alpha=${lp?.alpha} type=${lp?.type} title=${lp?.title} concealed=${dev.asfakul.yumeiro.online.ExtensionWindowWatch.isConcealed(v)} texts=${texts(v)}"
    }

    private fun has(t: String) = runCatching { rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 600) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    /** The Extensions page, the way a person gets there: Settings, then Extensions. */
    private fun openExtensions() {
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_layer_home") && has("settings_home") }
        settle()
        runCatching { rule.onNodeWithTag("settings_home", true).performScrollToNode(hasTestTag("settings_cat_extensions")) }; settle(400)
        wait("tag settings_cat_extensions") { has("settings_cat_extensions") }
        // r46: on the phone performScrollToNode leaves the row at the list's bottom edge, under the floating dock, so a
        // physical tap at its centre opened the Library tab (run 48137260827). The row's own click action is used.
        rule.onAllNodesWithTag("settings_cat_extensions", true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); settle(500)
        wait("Extensions page") { has("extensions_screen") && has("ext_shelf_tabs") }
        settle()
    }

    /** Windows of the extension that are really on screen: attached, shown, sized, opaque, not concealed. */
    private fun visibleNew(before: Set<View>): List<View> = rule.runOnUiThread<List<View>> {
        roots().filter { it !in before }.filter { v ->
            val lp = v.layoutParams as? WindowManager.LayoutParams
            v.isAttachedToWindow && v.isShown && v.width > 0 && v.height > 0 && (lp?.alpha ?: 1f) > 0.5f &&
                !dev.asfakul.yumeiro.online.ExtensionWindowWatch.isConcealed(v)
        }
    }

    @Test fun a_settingsButtonOpensEachExtensionsOwnWindow() {
        openExtensions()
        val results = LinkedHashMap<String, String>()
        val withSettings = ExtensionManager.state.value.installed.filter { it.enabled }.filter {
            (ExtensionManager.pluginOf(it.key) as? com.lagradost.cloudstream3.plugins.Plugin)?.openSettings != null
        }
        log("with settings: ${withSettings.map { it.name }}")
        for (ext in withSettings) {
            val tag = "extension_settings_${ext.internalName}"
            runCatching { rule.onAllNodes(hasScrollAction(), true)[0].performScrollToNode(hasTestTag(tag)) }; settle(400)
            wait("Settings button of ${ext.name}") { has(tag) }
            val before = rule.runOnUiThread<Set<View>> { roots().toSet() }
            AppMessages.current.value?.let { AppMessages.dismiss(it.id) }
            rule.onAllNodesWithTag(tag, true)[0].performClick()
            var shown = emptyList<View>()
            val end = SystemClock.uptimeMillis() + 8_000
            while (SystemClock.uptimeMillis() < end) { shown = visibleNew(before); if (shown.isNotEmpty()) break; SystemClock.sleep(250) }
            // Past the guard's last recheck: a window concealed late would fail here.
            SystemClock.sleep(5_500)
            shown = visibleNew(before)
            val all = rule.runOnUiThread<List<String>> { roots().filter { it !in before }.map { describe(it) } }
            val msg = AppMessages.current.value?.text
            log("${ext.name}: visible=${shown.size} message=$msg windows=$all")
            FirstRun.shot("r45_ext_${ext.internalName}")
            results[ext.name] = if (shown.isNotEmpty()) "PASS" else "FAIL message=$msg windows=$all"
            // Close the extension's window(s) with Back, only while one is still open (Back must not leave the app).
            repeat(3) { if (visibleNew(before).isNotEmpty()) { androidx.test.espresso.Espresso.pressBackUnconditionally(); SystemClock.sleep(800) } }
            wait("${ext.name} closed, Extensions page back") { visibleNew(before).isEmpty() && has("extensions_screen") }
        }
        log("R45EXT_RESULTS $results")
        WANT.forEach { n -> assertTrue("$n was not installed: ${results.keys}", results.keys.any { it.equals(n, true) }) }
        val bad = results.filterValues { it != "PASS" }
        assertTrue("settings did not open: $bad", bad.isEmpty())
        log("R45EXT_RESULT_A PASS")
    }

    /** A stale host (the activity CommonActivity kept was destroyed) must not stop settings opening. */
    @Test fun b_settingsOpenWhenTheRememberedActivityIsGone() {
        openExtensions()
        val ext = ExtensionManager.state.value.installed.first { it.internalName == "NetMirror" && it.sourceUrl.contains("eclipsia") }
        val open = (ExtensionManager.pluginOf(ext.key) as com.lagradost.cloudstream3.plugins.Plugin).openSettings!!
        val before = rule.runOnUiThread<Set<View>> { roots().toSet() }
        var result: Result<Unit>? = null
        rule.runOnUiThread {
            // An Activity needs a Looper to be built, so it is made on the main thread.
            val dead = object : android.app.Activity() { override fun isDestroyed() = true; override fun isFinishing() = true }
            com.lagradost.cloudstream3.CommonActivity.setActivityInstance(dead)
            result = dev.asfakul.yumeiro.online.ExtensionSetup.openSettings(rule.activity, ext.key, open)
            com.lagradost.cloudstream3.CommonActivity.setActivityInstance(rule.activity)
        }
        SystemClock.sleep(2_000)
        val shown = visibleNew(before)
        log("b result=$result visible=${shown.size}")
        assertTrue("opened without an error: $result", result?.isSuccess == true)
        assertTrue("NetMirror's window is on screen", shown.isNotEmpty())
        repeat(3) { if (visibleNew(before).isNotEmpty()) { androidx.test.espresso.Espresso.pressBackUnconditionally(); SystemClock.sleep(800) } }
        log("R45EXT_RESULT_B PASS")
    }

    private companion object { val WANT = listOf("Eclipsia", "NetMirror") }
}
