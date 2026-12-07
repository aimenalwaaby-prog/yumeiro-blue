/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionScanner
import dev.asfakul.yumeiro.ui.screens.online.ExtensionReviewHost
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 25: an extension whose update the safety check flags is not auto-updated, and its update popup came back
 * again and again after "Not now". "Never show again" silences that one extension: no popup from Update all,
 * background checks or restores; its own Update button still asks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExtensionUpdateNeverTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val flagged = ExtensionScanner.Report(
        ExtensionScanner.Level.CAUTION, listOf(ExtensionScanner.Finding(ExtensionScanner.Level.CAUTION, "Loads code", "DexClassLoader")),
    )

    @Before fun clean() {
        ctx.getSharedPreferences("yu_ext_update_never", Context.MODE_PRIVATE).edit().clear().commit()
        ExtensionReview.resetMutedForTests(); ExtensionReview.attach(ctx)
    }
    @After fun tidy() { ExtensionReview.answer(false); ExtensionReview.resetMutedForTests() }

    private fun ask(mode: ExtensionReview.Mode, isUpdate: Boolean, key: String = "repo.aniketo"): CompletableDeferred<Boolean> {
        val out = CompletableDeferred<Boolean>()
        CoroutineScope(Dispatchers.Main).launch { out.complete(ExtensionReview.decide(mode, "Aniketo", 9, "test repo", isUpdate, flagged, key)) }
        return out
    }
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    @Test fun neverShowAgainSilencesThatExtensionsUpdatePopup() {
        rule.setContent { MTPlayerTheme { ExtensionReviewHost() } }
        rule.waitForIdle()
        val first = ask(ExtensionReview.Mode.IF_RISKY, isUpdate = true)
        rule.waitForIdle()
        assertTrue("the update popup offers Never show again", has("extension_review_never") && has("extension_review_cancel"))
        rule.onAllNodesWithTag("extension_review_never", true)[0].performClick()
        rule.waitForIdle()
        assertEquals(false, first.getCompleted())
        assertTrue(ExtensionReview.updateMuted("repo.aniketo"))

        // Update all / background / restore: no popup any more.
        val again = ask(ExtensionReview.Mode.IF_RISKY, isUpdate = true)
        rule.waitForIdle()
        assertNull("no popup for the silenced extension", ExtensionReview.pending.value)
        assertEquals(false, again.getCompleted())
        assertFalse(has("extension_review"))

        // Another extension still asks.
        ask(ExtensionReview.Mode.IF_RISKY, isUpdate = true, key = "repo.other")
        rule.waitForIdle()
        assertTrue(has("extension_review"))
        ExtensionReview.answer(false); rule.waitForIdle()

        // The user's own Update tap on it still asks.
        ask(ExtensionReview.Mode.ALWAYS, isUpdate = true)
        rule.waitForIdle()
        assertTrue("its own Update button still asks", has("extension_review"))
    }

    @Test fun notNowOnlyClosesAndTheChoiceIsKeptAcrossRestarts() {
        rule.setContent { MTPlayerTheme { ExtensionReviewHost() } }
        rule.waitForIdle()
        val a = ask(ExtensionReview.Mode.IF_RISKY, isUpdate = true)
        rule.waitForIdle()
        rule.onAllNodesWithTag("extension_review_cancel", true)[0].performClick(); rule.waitForIdle()
        assertEquals(false, a.getCompleted())
        assertFalse("Not now doesn't silence", ExtensionReview.updateMuted("repo.aniketo"))

        ExtensionReview.muteUpdates("repo.aniketo")
        ExtensionReview.resetMutedForTests(); ExtensionReview.attach(ctx)
        assertTrue("kept after an app restart", ExtensionReview.updateMuted("repo.aniketo"))
        assertTrue(ExtensionReview.silenced(ExtensionReview.Mode.AUTO, true, "repo.aniketo"))
        assertFalse(ExtensionReview.silenced(ExtensionReview.Mode.ALWAYS, true, "repo.aniketo"))
        assertFalse("a first install is never silenced", ExtensionReview.silenced(ExtensionReview.Mode.IF_RISKY, false, "repo.aniketo"))
    }

    @Test fun aFirstInstallHasNoNeverButton() {
        rule.setContent { MTPlayerTheme { ExtensionReviewHost() } }
        rule.waitForIdle()
        ask(ExtensionReview.Mode.ALWAYS, isUpdate = false)
        rule.waitForIdle()
        assertTrue(has("extension_review"))
        assertFalse(has("extension_review_never"))
    }
}
