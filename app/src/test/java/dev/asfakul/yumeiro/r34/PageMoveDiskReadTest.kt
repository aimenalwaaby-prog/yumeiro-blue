/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.startup.PrefsWarmup
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r34 item 11: StrictMode on the nav-lag device run showed settings files read on the main thread at start and on
 * the first move to Library (the activity card). Each must be loaded by the background warm-up first.
 */
class PageMoveDiskReadTest {
    @Test fun filesReadOnMainAreWarmed() {
        val missing = listOf("yu_top_nav", "yumix_defaults", "yumeiro_catalog", "activity_log", "_profile_pass").filter { it !in PrefsWarmup.FIRST_FRAME }
        assertTrue("not warmed: $missing", missing.isEmpty())
        assertTrue("yumix_defaults is opened under the profile's name", "yumix_defaults" in PrefsWarmup.PER_PROFILE_TOO)
    }

    @Test fun activityListIsDecodedOffMain() {
        val src = File("src/main/java/dev/asfakul/yumeiro/startup/PrefsWarmup.kt").readText()
        assertTrue("ActivityLog.ensureLoaded must run in the warm-up thread", src.contains("stats.ActivityLog.ensureLoaded(app)"))
    }
}
