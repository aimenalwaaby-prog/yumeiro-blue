/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.telegram.td.TdEngine
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgCache
import dev.asfakul.yumeiro.online.web.SavedSites
import dev.asfakul.yumeiro.ui.screens.sites.TelegramAccountScreen
import dev.asfakul.yumeiro.ui.screens.sites.WebSitesScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * r31 §11 (group I) on a device, phones and TV, real TDLib, no account:
 *  a) the hub: Telegram mark, Home / Chats / Channels tabs, a sign-in card on Home (QR and phone), tools in a sheet;
 *  b) the storage card shows what Telegram keeps on the phone and Clear empties it;
 *  c) QR sign-in: TDLib hands a tg://login link and the page draws the code; "use the phone number" starts over
 *     at the phone question.
 *
 * Old code: no tabs, no sign-in card, no storage card, no QR sign-in (phone only).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR31TelegramDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val tv = Edition.isTv

    private fun log(s: String) = Log.i("YuR31Telegram", s)
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitTag(tag: String, ms: Long = 15_000) = runCatching { compose.waitUntil(ms) { has(tag) }; true }.getOrDefault(false)
    private fun waitOk(ms: Long = 15_000, ok: () -> Boolean) = runCatching { compose.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun click(tag: String) {
        compose.onAllNodesWithTag(tag, true).onFirst().let { n -> if (tv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick() }
        compose.waitForIdle()
    }
    private fun text(tag: String): String = compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()

    private fun hub() {
        inst.runOnMainSync {
            SavedSites.init(ctx)
            SavedSites.sites.value.filter { SavedSites.kindOf(it.url) == SavedSites.Kind.TELEGRAM }.forEach { SavedSites.remove(ctx, it.url) }
            SavedSites.add(ctx, "@yur31hub")
        }
        compose.setContent { CompositionLocalProvider(LocalTvMode provides tv) { MTPlayerTheme { WebSitesScreen(onBack = {}, only = SavedSites.Kind.TELEGRAM) } } }
        assertTrue("the Telegram page did not open", waitTag("telegram_screen"))
    }

    @After fun tearDown() {
        inst.runOnMainSync { SavedSites.sites.value.filter { SavedSites.kindOf(it.url) == SavedSites.Kind.TELEGRAM }.forEach { SavedSites.remove(ctx, it.url) } }
        runBlocking { TgAccounts.closeAll() }
        TgAccounts.useTestDc = false
    }

    @Test fun a_hubHasTabsSignInCardAndToolsSheet() {
        runBlocking { TgAccounts.closeAll() }
        val enabled = TgAccounts.enabled(ctx); val signedIn = TgAccounts.signedInHint(ctx)
        log("R31TG_A enabled=$enabled signedIn=$signedIn tv=$tv")
        hub()
        assertFalse("r31c item 16: no Telegram logo in the header", has("tg_brand"))
        if (enabled) {
            for (i in 0..2) assertTrue("tab $i", has("tg_tab_$i"))
            // Signed out with a saved channel: the page opens on Channels.
            assertTrue("opens on Channels", waitTag("tg_home_list"))
            click("tg_tab_0")
            if (!signedIn) {
                assertTrue("sign-in card on Home", waitTag("tg_signin_hero"))
                assertTrue("QR and phone ways", has("tg_hero_qr") && has("tg_hero_phone"))
                FirstRun.shot("r31tg_a_home")
                click("tg_hero_qr")
                assertTrue("QR sign-in opens", waitTag("tg_account", 10_000) || has("tg_keys"))
                click("subpage_back")
                assertTrue("back on the hub", waitTag("telegram_screen", 10_000))
            }
        }
        click("tg_more")
        assertTrue("tools sheet", waitTag("tg_tools_sheet", 5_000))
        for (t in listOf("site_import", "site_export", "site_help", "tg_storage")) assertTrue("tools: $t", has(t))
        FirstRun.shot("r31tg_a_tools")
        log("R31TG_RESULT_A PASS")
    }

    @Test fun b_storageCardShowsSizeAndClearEmptiesIt() {
        runBlocking { TgAccounts.closeAll() }
        val dir = File(TgCache.filesDir(ctx), "videos").apply { mkdirs() }
        val seed = File(dir, "yu_r31_seed.mp4")
        seed.outputStream().use { o -> val b = ByteArray(1 shl 20); repeat(3) { o.write(b) } }
        val bytes = runBlocking { TgCache.sizeBytes(ctx) }
        assertTrue("seeded $bytes", bytes >= 3L shl 20)
        hub()
        click("tg_more")
        assertTrue("storage card", waitTag("tg_storage", 5_000))
        val label = TgCache.Rules.label(bytes)
        assertTrue("size shown ('${text("tg_storage_size")}' wants $label)", waitOk(10_000) { text("tg_storage_size").contains(label) })
        FirstRun.shot("r31tg_b_storage")
        click("tg_storage_clear")
        assertTrue("asks first", waitTag("tg_storage_clear_confirm", 5_000))
        click("tg_storage_clear_confirm")
        assertTrue("file removed", waitOk(15_000) { !seed.exists() })
        assertTrue("size reads 0 MB ('${text("tg_storage_size")}')", waitOk(10_000) { text("tg_storage_size").contains(TgCache.Rules.label(0)) })
        assertEquals(0L, runBlocking { TgCache.sizeBytes(ctx) })
        log("R31TG_RESULT_B PASS")
    }

    @Test fun c_qrSignInDrawsTheCodeAndPhoneStartsOver() {
        assertTrue("no engine pin for " + android.os.Build.SUPPORTED_ABIS.toList(), TdEngine.available())
        val enabled = TgAccounts.enabled(ctx)
        log("R31TG_C enabled=$enabled tv=$tv")
        assertTrue("Telegram sign-in is not enabled in this build", enabled)
        runBlocking { TgAccounts.closeAll() }
        TgAccounts.useTestDc = true
        var signedIn = false
        compose.setContent {
            CompositionLocalProvider(LocalTvMode provides tv) { MTPlayerTheme { TelegramAccountScreen(onBack = {}, onSignedIn = { signedIn = true }, preferQr = true) } }
        }
        assertTrue("account page", waitTag("tg_account"))
        assertTrue("a QR code from TDLib (waiting=${has("tg_qr_waiting")} starting=${has("tg_starting")})", waitTag("tg_qr_code", 180_000))
        FirstRun.shot("r31tg_c_qr")
        assertFalse(signedIn)
        click("tg_qr_phone")
        assertTrue("phone question after leaving QR (starting=${has("tg_starting")})", waitTag("tg_phone", 120_000))
        assertTrue("and a way back to QR", has("tg_use_qr"))
        FirstRun.shot("r31tg_c_phone")
        click("tg_use_qr")
        assertTrue("QR again", waitTag("tg_qr_code", 120_000))
        log("R31TG_RESULT_C PASS")
    }
}
