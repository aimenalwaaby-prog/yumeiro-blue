/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.subtitles.SubtitleHub
import dev.asfakul.yumeiro.ui.screens.online.TranslateSubtitlesCard
import dev.asfakul.yumeiro.ui.screens.settings.OnlinePart
import dev.asfakul.yumeiro.ui.screens.settings.OnlineSettingsCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 51 (owner: "a input box to type language codes — what if a user doesn't know the code? There should be a
 * dropdown to select and search country, even country has different languages like India has Hindi, Tamil, Telugu,
 * Kannada… subtitle translation should support all languages… increase subtitle search range, fast").
 *
 * Real screens and the real network (no mocks):
 *  - settings_picker: Settings → Subtitles & intros → Subtitle search language opens a picker, By country → India
 *    lists Hindi, Tamil, Telugu and Kannada, and picking Tamil saves "ta". Fail-before: a text box for a code.
 *  - translate_any: the subtitle translation language offers Tamil and Swahili (old list: 13 languages, neither).
 *  - keyless_all: with no site keys, an all-languages search for Breaking Bad S01E02 comes back from a keyless site
 *    with at least 10 languages, within 15 s. Fail-before: no key → no sites → nothing.
 *  - keyless_one: a Spanish search keeps only Spanish.
 * Log tag YuR28SubWorld, lines GR28_SUBWORLD <check> PASS|FAIL.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28SubtitleWorldDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR28SubWorld", s)
    private fun mark(name: String, ok: Boolean, detail: String = "") = log("GR28_SUBWORLD $name ${if (ok) "PASS" else "FAIL"} $detail".trim())
    private fun exists(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun settingsPicker() {
        OnlineSettings.init(ctx)
        val before = OnlineSettings.subtitleLang.value
        compose.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize().background(Color.Black)) { OnlineSettingsCard(OnlinePart.SUBTITLES) } } }
        compose.waitForIdle()
        // The first "Change" on this page is the subtitle language row.
        compose.onAllNodesWithText("Change", useUnmergedTree = true)[0].performClick()
        compose.waitForIdle()
        val picker = exists("lang_picker")
        val codeBox = exists("setting_key_field")
        mark("settings_opens_picker", picker && !codeBox, "picker=$picker codeBox=$codeBox")
        var india = false
        var saved = false
        if (picker) {
            compose.onNodeWithTag("lang_picker_tab_country", useUnmergedTree = true).performClick()
            compose.onNodeWithTag("lang_picker_search", useUnmergedTree = true).performTextInput("India")
            compose.waitForIdle()
            compose.onNodeWithTag("lang_country_IN", useUnmergedTree = true).performClick()
            compose.waitForIdle()
            val list = compose.onNodeWithTag("lang_picker_list", useUnmergedTree = true)
            val found = listOf("hi", "ta", "te", "kn").associateWith { code ->
                runCatching { list.performScrollToNode(hasTestTag("lang_pick_$code")); true }.getOrDefault(false)
            }
            india = found.values.all { it }
            mark("india_languages", india, found.toString())
            list.performScrollToNode(hasTestTag("lang_pick_ta"))
            compose.onNodeWithTag("lang_pick_ta", useUnmergedTree = true).performClick()
            compose.waitForIdle()
            saved = OnlineSettings.subtitleLang.value == "ta"
            mark("picked_tamil_saved", saved, "now=${OnlineSettings.subtitleLang.value}")
        } else mark("india_languages", false, "no picker")
        OnlineSettings.setSubtitleLang(ctx, before)
        assertTrue("settings language is picked, not typed", picker && !codeBox)
        assertTrue("India lists Hindi, Tamil, Telugu, Kannada", india)
        assertTrue("Tamil saved", saved)
    }

    @Test fun translateAny() {
        compose.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize().background(Color.Black)) { TranslateSubtitlesCard({ 0L }) } } }
        compose.waitForIdle()
        compose.onNodeWithTag("subtitle_translate_lang", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        val picker = exists("lang_picker")
        val got = mutableMapOf<String, Boolean>()
        if (picker) {
            for ((q, code) in listOf("Swahili" to "sw", "Tamil" to "ta")) {
                val field = compose.onNodeWithTag("lang_picker_search", useUnmergedTree = true)
                field.performTextClearance()
                field.performTextInput(q)
                compose.waitForIdle()
                got[code] = exists("lang_pick_$code")
            }
            if (got["ta"] == true) compose.onNodeWithTag("lang_pick_ta", useUnmergedTree = true).performClick()
        } else {
            // The old dropdown: count what it offers.
            val items = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("subtitle_translate_lang_menu"), useUnmergedTree = true).fetchSemanticsNodes().size
            got["sw"] = exists("subtitle_translate_lang_sw"); got["ta"] = exists("subtitle_translate_lang_ta")
            log("GR28_SUBWORLD old_dropdown menus=$items")
        }
        compose.waitForIdle()
        val ok = got["sw"] == true && got["ta"] == true
        mark("translate_any", ok, "picker=$picker $got")
        val shows = compose.onAllNodesWithText("Tamil", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        mark("translate_tamil_selected", ok && shows)
        assertTrue("translation offers Swahili and Tamil: $got", ok)
    }

    @Test fun keylessSearch() = runBlocking {
        OnlineSettings.init(ctx)
        val keys = listOf(OnlineSettings.openSubtitlesKey.value, OnlineSettings.subdlKey.value, OnlineSettings.subsourceKey.value)
        log("GR28_SUBWORLD keys_set=${keys.count { it.isNotBlank() }}")
        val client = NetworkClient.get(ctx)
        val t0 = System.currentTimeMillis()
        val all = SubtitleHub.search(client, "Breaking Bad", "tt0903747", 1, 2, "all")
        val ms = System.currentTimeMillis() - t0
        val langs = all.hits.map { it.language }.toSet()
        val keyless = all.hits.count { it.provider == "OpenSubtitles v3" || it.provider == "SubtitleCat" }
        log("GR28_SUBWORLD all providers=${all.providers} hits=${all.hits.size} langs=${langs.size} $langs keyless=$keyless errors=${all.errors} ms=$ms")
        val okAll = keyless > 0 && langs.size >= 10 && ms < 15_000
        mark("keyless_all", okAll, "langs=${langs.size} keyless=$keyless ms=$ms")
        val es = SubtitleHub.search(client, "Breaking Bad", "tt0903747", 1, 2, "es")
        val esLangs = es.hits.map { it.language }.toSet()
        val okEs = es.hits.isNotEmpty() && esLangs == setOf("es")
        mark("keyless_one", okEs, "hits=${es.hits.size} langs=$esLangs providers=${es.providers}")
        assertTrue("all-languages keyless search", okAll)
        assertTrue("one language search keeps that language", okEs)
    }
}
