/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r35

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextEquals
import dev.asfakul.yumeiro.ui.screens.settings.DeviceCodeDialog
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R35 item 3: the Trakt / Simkl code window must never trap the user. Cancel, Back and the code's
 * own expiry all close it (each calls onCancel, which stops the sign-in wait).
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class DeviceCodeDialogTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(expires: Int = 600, onCancel: () -> Unit) = rule.setContent {
        MTPlayerTheme {
            DeviceCodeDialog(service = "Trakt", userCode = "AB12CD34", url = "https://trakt.tv/activate", expiresSec = expires,
                tag = "trakt", note = "note", onOpen = {}, onCancel = onCancel)
        }
    }

    @Test fun cancelButtonClosesIt() {
        var cancelled = 0
        show { cancelled++ }
        rule.onNodeWithTag("trakt_code", true).assertTextEquals("AB12CD34")
        rule.onNodeWithTag("trakt_code_cancel", true).performClick()
        rule.waitForIdle()
        assertEquals(1, cancelled)
    }

    @Test fun backClosesIt() {
        var cancelled = 0
        show { cancelled++ }
        rule.waitForIdle()
        rule.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals("Back must not be swallowed", 1, cancelled)
    }

    @Test fun expiryClosesIt() {
        var cancelled = 0
        rule.mainClock.autoAdvance = false
        show(expires = 3) { cancelled++ }
        rule.mainClock.advanceTimeBy(4_500)
        rule.waitForIdle()
        assertEquals(1, cancelled)
    }
}
