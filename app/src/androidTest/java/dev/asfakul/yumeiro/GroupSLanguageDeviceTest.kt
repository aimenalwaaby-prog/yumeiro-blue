/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.util.Log
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.screens.settings.AppearanceSettingsCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * F2 (beta chapter, Group S): the app language, picked in the real Settings › Appearance › Language dialog, then
 * checked in the real app window (MainActivity): translated text, plural forms, right-to-left layout for Arabic,
 * the pick surviving a recreate, and going back to the device language. Uses only UI tags, the preference file and
 * resource names, so it also runs (and fails) on the code before F2. Log tag YuGroupS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupSLanguageDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuGroupS", s)

    // Android 13+ asks for the notification (and media) permission when MainActivity opens; that system dialog
    // pauses the app and the recreate below needs it resumed. Granted up front like the other MainActivity tests.
    // (run 45940770266: READ_MEDIA_AUDIO was still asked, so the shared list FirstRun.grant() is used.)
    @Before fun grant() = FirstRun.grant()

    // F19: a language change restarts the app. Here the restart is stood in for (it would end the test process): the
    // hook does what the new process does first, start making text in the saved language.
    private val restarts = java.util.concurrent.atomic.AtomicInteger()
    @Before fun standInForRestart() {
        dev.asfakul.yumeiro.backup.Restart.testHook = { c ->
            restarts.incrementAndGet()
            dev.asfakul.yumeiro.l10n.Tr.markProcess(dev.asfakul.yumeiro.l10n.AppLanguage.saved(c))
        }
    }
    @org.junit.After fun clearRestartHook() { dev.asfakul.yumeiro.backup.Restart.testHook = null }
    private fun savedTag() = ctx.getSharedPreferences("mt_language", Context.MODE_PRIVATE).getString("tag", null)

    /** Opens the picker, types [search] (R28-24: the list is long, so the test finds a language like a person). */
    private fun pick(optionTag: String, wantSaved: String, search: String? = if (optionTag == "language_device") null else wantSaved) {
        rule.setContent {
            CompositionLocalProvider(LocalTvMode provides Edition.isTv) {
                MTPlayerTheme { FirstRun.AppBackground { Column(Modifier.verticalScroll(rememberScrollState())) { AppearanceSettingsCard() } } }
            }
        }
        val found = runCatching {
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("settings_language", true).fetchSemanticsNodes().isNotEmpty() }
        }.isSuccess
        log("GROUPS pick $optionTag row=$found")
        assertTrue("F2: Settings › Appearance has no Language row", found)
        rule.onNodeWithTag("settings_language", true).performScrollTo().performClick()
        if (search != null) {
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("language_search", true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("language_search", true).performTextInput(search)
            rule.waitForIdle()
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(optionTag, true).fetchSemanticsNodes().isNotEmpty() }
        FirstRun.shot("groups_f2_dialog_${optionTag.removePrefix("language_")}")
        rule.onNodeWithTag(optionTag, true).performClick()
        // The pick is stored before the window redraws in the new language.
        val t0 = System.currentTimeMillis()
        while (savedTag() != wantSaved && System.currentTimeMillis() - t0 < 5_000) Thread.sleep(50)
        log("GROUPS pick $optionTag saved=${savedTag()}")
        assertEquals("F2: the pick is kept", wantSaved, savedTag())
        log("GROUPS pick $optionTag restarts=${restarts.get()}")
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private class Seen(val lang: String, val close: String, val rtl: Boolean, val plural2: String, val country: String = "", val favorites: String = "")

    private fun inApp(): Seen {
        var seen: Seen? = null
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            val read = {
                sc.onActivity { a ->
                    val id = a.resources.getIdentifier("close", "string", a.packageName)
                    val pl = a.resources.getIdentifier("vault_sources", "plurals", a.packageName)
                    val fav = a.resources.getIdentifier("favorites", "string", a.packageName)
                    seen = Seen(
                        a.resources.configuration.locales[0].language,
                        if (id == 0) "<no string resource>" else a.getString(id),
                        a.window.decorView.layoutDirection == View.LAYOUT_DIRECTION_RTL,
                        if (pl == 0) "<no plural>" else a.resources.getQuantityString(pl, 2, 2),
                        a.resources.configuration.locales[0].country,
                        if (fav == 0) "<no string>" else a.getString(fav),
                    )
                }
            }
            read()
            val first = seen!!
            sc.recreate()
            read()
            val again = seen!!
            log("GROUPS app lang=${first.lang}/${again.lang} close=${first.close}/${again.close} rtl=${first.rtl}/${again.rtl} plural2=${first.plural2}")
            assertEquals("F2: the language survives a recreate", first.close, again.close)
            assertEquals("F2: layout direction survives a recreate", first.rtl, again.rtl)
        }
        FirstRun.shot("groups_f2_app_${seen!!.lang}")
        return seen!!
    }

    @Test fun a_bangla() {
        pick("language_bn", "bn")
        val s = inApp()
        val ok = s.lang == "bn" && s.close == "বন্ধ করুন" && !s.rtl && s.plural2.endsWith("টি সোর্স")
        log("GROUPS_RESULT a ${if (ok) "PASS" else "FAIL"}")
        assertEquals("F2: Bangla locale", "bn", s.lang)
        assertEquals("F2: Bangla text", "বন্ধ করুন", s.close)
        assertTrue("F2: Bangla is left-to-right", !s.rtl)
        // Bangla digits are allowed (২ or 2): only the counted form is checked.
        assertTrue("F2: Bangla plural (${s.plural2})", s.plural2.endsWith("টি সোর্স"))
    }

    @Test fun b_arabicRightToLeft() {
        pick("language_ar", "ar")
        val s = inApp()
        val ok = s.lang == "ar" && s.close == "إغلاق" && s.rtl && s.plural2 == "مصدران"
        log("GROUPS_RESULT b ${if (ok) "PASS" else "FAIL"}")
        assertEquals("F2: Arabic locale", "ar", s.lang)
        assertEquals("F2: Arabic text", "إغلاق", s.close)
        assertTrue("F2: Arabic lays out right-to-left", s.rtl)
        assertEquals("F2: Arabic dual plural", "مصدران", s.plural2)
    }

    // r28 item 24: Banglish (Bangla written in Latin letters) is a third pick next to Bangla and English, and its
    // text reads like typed Banglish: Bangla grammar, English loanwords kept ("source", not "উৎস" spelled out).
    @Test fun b2_banglish() {
        pick("language_bn-Latn", "bn-Latn")
        val s = inApp()
        var category = ""
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            sc.onActivity { a ->
                val id = a.resources.getIdentifier("search_all_sources", "string", a.packageName)
                category = if (id == 0) "<no string>" else a.getString(id)
            }
        }
        val latin = s.close.all { it.code < 0x0980 || it.code > 0x09FF }
        val ok = s.lang == "bn" && s.close == "Bondh korun" && latin && !s.rtl && s.plural2.endsWith("ti source")
        log("GROUPS b2 lang=${s.lang} close=${s.close} plural2=${s.plural2} search=$category")
        log("GROUPS_RESULT b2 ${if (ok) "PASS" else "FAIL"}")
        assertEquals("r28-24: Banglish uses the Bangla locale", "bn", s.lang)
        assertEquals("r28-24: Banglish text", "Bondh korun", s.close)
        assertTrue("r28-24: Banglish is Latin letters only (${s.close})", latin)
        assertTrue("r28-24: Banglish plural keeps the English word (${s.plural2})", s.plural2.endsWith("ti source"))
        assertEquals("r28-24: Banglish keeps loanwords", "Sob source khujun", category)
        assertTrue("r28-24: Banglish is left-to-right", !s.rtl)
    }

    /**
     * R28-24: a regional variant is picked on its own (search by its English region name), keeps its region in the
     * app's locale (dates and numbers follow it), and shows its family's text where it words nothing differently.
     * The search narrows the list: other languages are gone while it is typed.
     */
    @Test fun b3_regionalVariantFoundBySearch() {
        pick("language_ar-EG", "ar-EG", search = "Egypt")
        val s = inApp()
        val ok = s.lang == "ar" && s.country == "EG" && s.close == "إغلاق" && s.rtl
        log("GROUPS b3 lang=${s.lang} country=${s.country} close=${s.close} rtl=${s.rtl}")
        log("GROUPS_RESULT b3 ${if (ok) "PASS" else "FAIL"}")
        assertEquals("r28-24: Egyptian Arabic uses the Arabic locale", "ar", s.lang)
        assertEquals("r28-24: the region is kept", "EG", s.country)
        assertEquals("r28-24: falls back to Modern Standard Arabic text", "إغلاق", s.close)
        assertTrue("r28-24: right-to-left", s.rtl)
    }

    @Test fun b4_searchNarrowsTheList() {
        rule.setContent {
            CompositionLocalProvider(LocalTvMode provides Edition.isTv) {
                MTPlayerTheme { FirstRun.AppBackground { Column(Modifier.verticalScroll(rememberScrollState())) { AppearanceSettingsCard() } } }
            }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("settings_language", true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("settings_language", true).performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("language_search", true).fetchSemanticsNodes().isNotEmpty() }
        val before = rule.onAllNodesWithTag("language_en", true).fetchSemanticsNodes().size
        rule.onNodeWithTag("language_search", true).performTextInput("Banglish")
        rule.waitForIdle()
        val en = rule.onAllNodesWithTag("language_en", true).fetchSemanticsNodes().size
        val bl = rule.onAllNodesWithTag("language_bn-Latn", true).fetchSemanticsNodes().size
        FirstRun.shot("groups_r28_24_search")
        log("GROUPS b4 en before=$before after=$en banglish=$bl")
        log("GROUPS_RESULT b4 ${if (before == 1 && en == 0 && bl == 1) "PASS" else "FAIL"}")
        assertEquals("r28-24: English is listed before searching", 1, before)
        assertEquals("r28-24: English is filtered out by the search", 0, en)
        assertEquals("r28-24: the match is listed", 1, bl)
    }

    /** R28-24: English variants differ only in spelling (generated by rules): UK "Favourites", US "Favorites". */
    @Test fun b5_britishSpelling() {
        pick("language_en-GB", "en-GB", search = "UK")
        val s = inApp()
        log("GROUPS b5 lang=${s.lang} country=${s.country} favorites=${s.favorites}")
        log("GROUPS_RESULT b5 ${if (s.lang == "en" && s.country == "GB" && s.favorites == "Favourites") "PASS" else "FAIL"}")
        assertEquals("r28-24: British English", "GB", s.country)
        assertEquals("r28-24: British spelling", "Favourites", s.favorites)
    }

    @Test fun c_backToDeviceLanguage() {
        pick("language_device", "")
        val s = inApp()
        val dev = android.content.res.Resources.getSystem().configuration.locales[0].language
        log("GROUPS c device=$dev app=${s.lang} close=${s.close}")
        val ok = s.lang == dev && (dev != "en" || s.close == "Close") && !s.rtl
        log("GROUPS_RESULT c ${if (ok) "PASS" else "FAIL"}")
        assertEquals("F2: follows the device language again", dev, s.lang)
        if (dev == "en") assertEquals("F2: English text again", "Close", s.close)
        assertTrue("F2: left-to-right again", !s.rtl)
        if (Build.VERSION.SDK_INT >= 33) {
            val sys = ctx.getSystemService(android.app.LocaleManager::class.java).applicationLocales
            assertEquals("F2: Android's per-app language is cleared too", LocaleList.getEmptyLocaleList(), sys)
        }
    }
}
