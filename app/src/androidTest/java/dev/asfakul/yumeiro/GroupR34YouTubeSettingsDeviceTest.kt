/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.youtube.YtPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r34 items 26 + 27 in the real app: Settings search "Autoplay next" finds Settings → YouTube; the page has
 * Autoplay next, Background play, Video codec and Audio sample rate, and each choice is kept.
 * Before: the page was "YouTube account" with sign-in only. Log tag YuR34YtSet; R34YTSET_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34YouTubeSettingsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching(cond).getOrDefault(false) }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r34ytset_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun press(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performScrollTo().performClick(); rule.waitForIdle() }

    @After fun reset() {
        YtPrefs.init(ctx)
        YtPrefs.setBackground(ctx, false); YtPrefs.setAutoNext(ctx, true)
        YtPrefs.setCodec(ctx, YtDownloadOptions.Codec.AUTO); YtPrefs.setAudioRate(ctx, 0)
    }

    @Test fun youTubeSettingsAreFoundAndKept() {
        YtPrefs.init(ctx)
        FirstRun.toTabs(rule)
        wait("Home tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_layer_home") }
        if (!has("settings_search")) FirstRun.tapVisible(rule, "settings_search_open")
        wait("search field") { has("settings_search") }
        rule.onAllNodesWithTag("settings_search", true).onFirst().performTextInput("Autoplay next")
        val hit = androidx.compose.ui.test.SemanticsMatcher("a Settings → YouTube result") { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.let { it.startsWith("settings_hit_youtube_") || it == "settings_cat_youtube" } == true
        }
        wait("Settings → YouTube in the results") { rule.onAllNodes(hit, true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hit, true).onFirst().performClick()
        wait("YouTube page with Playback and Downloads") { has("youtube_account") && has("yt_settings_playback") }
        // The search keyboard must not stay over the page that opened (TV run 47440231157 showed it did).
        rule.waitForIdle()
        var ime = true
        val until = System.currentTimeMillis() + 3_000L
        while (System.currentTimeMillis() < until) {
            rule.runOnUiThread { ime = android.os.Build.VERSION.SDK_INT >= 30 && rule.activity.window.decorView.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true }
            if (!ime) break
            Thread.sleep(200)
        }
        assertTrue("the search keyboard stayed open over Settings → YouTube", !ime)
        FirstRun.shot("r34ytset_page")

        val bg = YtPrefs.background.value
        press("yt_set_background")
        wait("Background play switched") { YtPrefs.background.value == !bg }
        press("yt_set_autonext")
        wait("Autoplay next switched off") { !YtPrefs.autoNext.value }
        press("yt_set_codec_VP9")
        wait("VP9 picked") { YtPrefs.codec.value == YtDownloadOptions.Codec.VP9 }
        press("yt_set_rate_48000")
        wait("48 kHz picked") { YtPrefs.audioRate.value == 48_000 }
        assertEquals("VP9 · 48 kHz", YtPrefs.downloadSummary())
        val saved = ctx.getSharedPreferences("yt_prefs", android.content.Context.MODE_PRIVATE)
        assertEquals("VP9", saved.getString("codec", null)); assertEquals(48_000, saved.getInt("audio_rate", 0))
        FirstRun.shot("r34ytset_picked")
        Log.i("YuR34YtSet", "R34YTSET_RESULT PASS")
    }
}
