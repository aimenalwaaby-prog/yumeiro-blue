/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.ExtensionJobs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

/**
 * r44 (owner bug): "while updating any extension, it shows: rememberCoroutineScope left the composition".
 * pageScopeShowsTheBug: the old pattern (page scope + runCatching around the install) on a page that goes away
 * mid-update hands that exact text to the error toast. extensionJobOutlivesThePage: the same update started with
 * ExtensionJobs finishes after the page is gone and reports no error.
 *
 * Log tag YuExtJobs: EJ_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR44ExtensionJobsDeviceTest {
    @get:Rule val compose = createComposeRule()
    private fun log(s: String) = Log.i("YuExtJobs", s)
    private var page by mutableStateOf(true)

    @Test fun pageScopeShowsTheBug() {
        val toast = AtomicReference<String?>(null)
        compose.setContent {
            if (page) Box {
                val scope = rememberCoroutineScope()
                LaunchedEffect(Unit) {
                    scope.launch { runCatching { delay(3_000); "updated" }.onFailure { toast.set(it.message) } }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { page = false }
        compose.waitUntil(5_000) { toast.get() != null }
        log("EJ old toast='${toast.get()}'")
        assertEquals("rememberCoroutineScope left the composition", toast.get())
        log("EJ_RESULT PASS reproduced")
    }

    @Test fun extensionJobOutlivesThePage() {
        val toast = AtomicReference<String?>(null)
        val done = AtomicReference<String?>(null)
        compose.setContent {
            if (page) Box {
                LaunchedEffect(Unit) {
                    ExtensionJobs.launch {
                        runCatching { delay(1_500); "updated" }
                            .onSuccess { done.set(it) }
                            .onFailure { if (!ExtensionJobs.isCancel(it)) toast.set(it.message) }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { page = false }
        compose.waitUntil(6_000) { done.get() != null || toast.get() != null }
        log("EJ new done=${done.get()} toast=${toast.get()}")
        assertNull("an error was shown after leaving the page", toast.get())
        assertEquals("updated", done.get())
        assertTrue(ExtensionJobs.isCancel(kotlinx.coroutines.CancellationException("x")))
        log("EJ_RESULT PASS outlives")
    }
}
