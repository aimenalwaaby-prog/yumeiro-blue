/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.ui.screens.settings.DeviceCodeDialog
import dev.asfakul.yumeiro.ui.screens.settings.TrackingScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R35 items 2/3 on a real Keystore: secrets are opened once, not on every draw, the Tracking screen opens
 * quickly with every tracker signed in, and the code window closes with Cancel.
 */
@RunWith(AndroidJUnit4::class)
class GroupR35TrackingDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val keys = listOf("anilist_token", "anilist_user", "mal_token", "mal_user", "kitsu_token", "kitsu_user",
        "trakt_token", "trakt_user", "simkl_token", "simkl_user", "lastfm_session", "lastfm_user")

    @After fun clean() { keys.forEach { OnlineSettings.setSecret(ctx, it, null) } }

    @Test fun secretsAreOpenedOnceNotOnEveryRead() {
        OnlineSettings.init(ctx)
        OnlineSettings.setSecret(ctx, "trakt_user", "r35user")
        val before = OnlineSettings.keystoreOpens
        val t0 = SystemClock.elapsedRealtime()
        repeat(200) { assertEquals("r35user", OnlineSettings.secret("trakt_user")) }
        val ms = SystemClock.elapsedRealtime() - t0
        val opens = OnlineSettings.keystoreOpens - before
        Log.i("R35", "200 reads: $opens Keystore opens, $ms ms")
        assertTrue("opened $opens times", opens <= 1)
        OnlineSettings.setSecret(ctx, "trakt_user", "changed")
        assertEquals("a new value is read, not the old copy", "changed", OnlineSettings.secret("trakt_user"))
    }

    @Test fun trackingScreenWithEveryTrackerSignedInOpensQuickly() {
        keys.forEach { OnlineSettings.setSecret(ctx, it, if (it.endsWith("_user")) "r35" else "tok-r35") }
        // R35b: as after a cold start, nothing opened yet. Each Keystore open took ~150 ms on the main thread.
        OnlineSettings.forgetOpenedForTests()
        val t0 = SystemClock.elapsedRealtime()
        compose.setContent { MTPlayerTheme { TrackingScreen(onBack = {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("tracker_trakt", true).fetchSemanticsNodes().isNotEmpty() }
        val ms = SystemClock.elapsedRealtime() - t0
        Log.i("R35", "Tracking screen first draw: $ms ms")
        assertTrue("took $ms ms", ms < 5_000)
        Log.i("R35", "Keystore opens on the main thread: ${OnlineSettings.keystoreOpensOnMain}")
        assertEquals("tokens opened on the main thread while Tracking drew", 0, OnlineSettings.keystoreOpensOnMain)
    }

    @Test fun codeWindowClosesWithCancel() {
        var cancelled = 0
        compose.setContent {
            MTPlayerTheme { DeviceCodeDialog("Trakt", "AB12CD34", "https://trakt.tv/activate", 600, "trakt", "note", onOpen = {}, onCancel = { cancelled++ }) }
        }
        compose.onNodeWithTag("trakt_code_cancel", true).performClick()
        compose.waitForIdle()
        assertEquals(1, cancelled)
    }

    /**
     * R35b item 3, end to end with the real Trakt service: Sign in asks auth.trakt.tv for a real code, the
     * code window shows it, and Back (not only Cancel) closes it. Before, Back was ignored and the window had
     * no Cancel, so the screen looked frozen. The browser hand-off is caught so the app stays in front.
     */
    @Test fun traktSignInShowsARealCodeAndBackClosesIt() {
        org.junit.Assume.assumeTrue("no Trakt client id in this build", dev.asfakul.yumeiro.tracking.Trakt.configured)
        val inst = InstrumentationRegistry.getInstrumentation()
        val filter = android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply { addDataScheme("https") }
        val browser = inst.addMonitor(filter, null, true)
        try {
            compose.setContent { MTPlayerTheme { TrackingScreen(onBack = {}) } }
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("tracker_trakt_signin", true).fetchSemanticsNodes().isNotEmpty() }
            // The Trakt card sits below the first screen on a phone: a tap off screen lands nowhere.
            compose.onNodeWithTag("tracker_trakt_signin", true).performScrollTo().performClick()
            val shown = runCatching { compose.waitUntil(30_000) { compose.onAllNodesWithTag("trakt_code", true).fetchSemanticsNodes().isNotEmpty() }; true }.getOrDefault(false)
            Log.i("R35", "trakt code window shown=$shown browserHits=${browser.hits}")
            assertTrue("no Trakt code window (network or client id)", shown)
            androidx.test.espresso.Espresso.pressBack()
            compose.waitForIdle()
            val gone = runCatching { compose.waitUntil(5_000) { compose.onAllNodesWithTag("trakt_code_dialog", true).fetchSemanticsNodes().isEmpty() }; true }.getOrDefault(false)
            Log.i("R35", "trakt code window closed by Back=$gone")
            assertTrue("Back did not close the Trakt code window", gone)
            // The screen still answers: Sign in is there again.
            assertTrue(compose.onAllNodesWithTag("tracker_trakt_signin", true).fetchSemanticsNodes().isNotEmpty())
        } finally { inst.removeMonitor(browser) }
    }
}
