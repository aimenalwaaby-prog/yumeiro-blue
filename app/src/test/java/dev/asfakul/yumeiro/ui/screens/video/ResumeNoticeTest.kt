/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** R28 item 35: the resume notice leaves SHOW_MS after it first showed, and stays gone for that open. */
class ResumeNoticeTest {
    private var t = 0L
    @Before fun setUp() { ResumeNotice.resetForTests(); ResumeNotice.now = { t } }
    @After fun tearDown() = ResumeNotice.resetForTests()

    @Test fun leavesAfterShowMsEvenIfMarkedShownAgain() {
        val k = ResumeNotice.key("v1", 9_400)
        assertTrue(ResumeNotice.mayShow(k))
        ResumeNotice.markShown(k)
        t += 3_000; ResumeNotice.markShown(k) // a recomposition must not push the deadline back
        assertFalse(ResumeNotice.expired(k))
        t += 3_000
        assertTrue(ResumeNotice.expired(k))
        assertFalse("does not come back in the same open", ResumeNotice.mayShow(k))
    }

    @Test fun notStartedUntilShown() {
        val k = ResumeNotice.key("v1", 9_000)
        t += 60_000
        assertFalse("never shown (floating/locked) → no deadline yet", ResumeNotice.expired(k))
    }

    @Test fun nextOpenShowsAgain() {
        val k = ResumeNotice.key("v1", 9_000)
        ResumeNotice.markShown(k); t += 7_000; ResumeNotice.expired(k)
        ResumeNotice.forget(k)
        assertTrue(ResumeNotice.mayShow(k))
    }

    @Test fun dismissIsFinal() {
        val k = ResumeNotice.key("v2", 12_000)
        ResumeNotice.markShown(k); ResumeNotice.dismiss(k)
        assertFalse(ResumeNotice.mayShow(k))
    }
}
