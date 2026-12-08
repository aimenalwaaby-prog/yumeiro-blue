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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    @Test fun a_everyExtensionSettingsOpensAVisibleWindow() {
        val results = LinkedHashMap<String, String>()
        val installed = ExtensionManager.state.value.installed.filter { it.enabled }
        for (ext in installed) {
            val plugin = ExtensionManager.pluginOf(ext.key) as? com.lagradost.cloudstream3.plugins.Plugin ?: continue
            val open = plugin.openSettings ?: continue
            val before = roots().toSet()
            var error: Throwable? = null
            rule.runOnUiThread {
                val host = com.lagradost.cloudstream3.CommonActivity.activity ?: rule.activity
                log("${ext.name}: opening on ${host.javaClass.name} resources=${plugin.resources != null}")
                runCatching { open(host) }.onFailure { error = it }
            }
            SystemClock.sleep(2_500)
            val fresh = rule.runOnUiThread<List<String>> { roots().filter { it !in before }.map { describe(it) } }
            val visible = rule.runOnUiThread<Boolean> {
                roots().filter { it !in before }.any { v ->
                    val lp = v.layoutParams as? WindowManager.LayoutParams
                    v.isAttachedToWindow && v.isShown && v.width > 0 && v.height > 0 && (lp?.alpha ?: 1f) > 0.5f &&
                        !dev.asfakul.yumeiro.online.ExtensionWindowWatch.isConcealed(v)
                }
            }
            log("${ext.name}: error=$error visible=$visible windows=$fresh")
            error?.let { Log.w("YuR45Ext", "${ext.name} threw", it) }
            FirstRun.shot("r45_ext_${ext.internalName}")
            results[ext.name] = if (visible && error == null) "PASS" else "FAIL error=${error?.javaClass?.simpleName}:${error?.message?.take(120)} windows=${fresh.size}"
            // Close whatever opened before the next one.
            repeat(2) { androidx.test.espresso.Espresso.pressBackUnconditionally(); SystemClock.sleep(600) }
        }
        log("R45EXT_RESULTS $results")
        assertTrue("no extension with settings was installed", results.isNotEmpty())
        WANT.forEach { n -> assertTrue("$n was not installed: ${results.keys}", results.keys.any { it.equals(n, true) }) }
        val bad = results.filterValues { it != "PASS" }
        assertTrue("settings did not open: $bad", bad.isEmpty())
        log("R45EXT_RESULT_A PASS")
    }

    private companion object { val WANT = listOf("Eclipsia", "NetMirror") }
}
