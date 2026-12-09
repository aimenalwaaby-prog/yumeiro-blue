/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.anime.MyAnimeList
import dev.asfakul.yumeiro.tracking.TrackThreshold
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import dev.asfakul.yumeiro.ui.screens.tracking.MalTrackButton
import dev.asfakul.yumeiro.ui.screens.tracking.TrackThresholdCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * r39 item 32 (MyAnimeList tracking) on a phone / TV emulator, against the real MAL API (built-in client id).
 *  a: a series is linked by typing `id:<MAL_ID>` (real MAL lookup), status / score / rewatches are set; signed out,
 *     the change waits on the phone, the series shows "failed" with a sign-in button; the link survives a restart;
 *     an automatic match never replaces a hand-made link.
 *  b: the "count as watched" percentage is configurable (default 85 %) and decides when progress is sent.
 * A real MAL sign-in (OAuth with an account) is in MANUAL_TESTS.md.
 * Log tag YuR39Mal; a line "R39MAL_RESULT_<x> PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GroupR39MalDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR39Mal", s)
    private val key = MalTrack.videoKey("YuR39MalSource", "yur39mal://fmab")
    private var thresholdBefore = TrackThreshold.DEFAULT

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 500) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        var done = false
        while (SystemClock.uptimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) { done = true; break }; settle(250) }
        assertTrue("$what (after ${ms}ms)", done)
    }
    private fun click(tag: String) {
        wait("tag $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); settle()
    }

    @After fun tearDown() {
        runCatching { MalTrack.unlink(ctx, key) }
        runCatching { TrackThreshold.set(ctx, thresholdBefore) }
    }

    @Test fun a_linkByIdSetStatusScoreAndKeepItWhileSignedOut() {
        assertTrue("the build has the MyAnimeList app id", MyAnimeList.clientId().isNotBlank())
        assertFalse("the test device is not signed in to MAL", MyAnimeList.signedIn)
        MalTrack.ensureLoaded(ctx)
        MalTrack.unlink(ctx, key); wait("clean start") { MalTrack.get(ctx, key) == null }
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MalTrackButton(key, "Fullmetal Alchemist: Brotherhood", manga = false) } } }
        click("mal_track_button")
        wait("Tracking sheet") { has("mal_track_sheet") }
        assertTrue("signed out: a sign-in button", has("mal_track_signin"))
        wait("search field") { has("mal_track_search") }
        // TV (runs 48128140741, 48133696922): with the TV keyboard up, Compose never went idle for performTextInput, so
        // the text is set through the field's own SetText action there (no keyboard). Phones still type it.
        val field = rule.onAllNodes(hasSetTextAction(), true).onFirst()
        if (dev.asfakul.yumeiro.Edition.isTv) field.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("id:5114")) }
        else field.performTextInput("id:5114")
        wait("MAL answers id:5114", 45_000) { has("mal_track_hit") }
        FirstRun.shot("r39_mal_a_id_hit")
        click("mal_track_hit")
        wait("linked by hand") { MalTrack.get(ctx, key)?.let { it.malId == 5114 && it.manual } == true }
        log("a linked ${MalTrack.get(ctx, key)}")
        click("mal_status_completed"); click("mal_score_9"); click("mal_rewatch_plus")
        click("mal_track_save")
        wait("change kept and tried", 20_000) {
            MalTrack.get(ctx, key)?.let { it.status == MalTrack.Status.COMPLETED && it.score == 9 && it.rewatches == 1 && it.dirty } == true
        }
        wait("signed out: failed, asks to sign in again") {
            MalTrack.get(ctx, key)?.let { it.sync == MalTrack.Sync.FAILED && it.error == MalTrack.ERR_SIGNED_OUT } == true
        }
        assertEquals(mapOf("status" to "completed", "score" to "9", "num_times_rewatched" to "1"), MalTrack.statusForm(MalTrack.get(ctx, key)!!))
        FirstRun.shot("r39_mal_a_failed_signin")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK); settle()
        wait("failed mark on the series button") { has("mal_track_dot_failed") }
        // An automatic match later never replaces the hand-made link.
        MalTrack.link(ctx, key, 1, false, "Some guess", manual = false); settle(800)
        assertEquals(5114, MalTrack.get(ctx, key)?.malId)
        // The link and the waiting change are kept on disk (a restart reads them back).
        MalTrack.resetForTests(); MalTrack.ensureLoaded(ctx)
        val back = MalTrack.get(ctx, key)
        log("a after reload $back")
        assertTrue("kept after restart: $back", back != null && back.malId == 5114 && back.manual && back.dirty && back.score == 9)
        log("R39MAL_RESULT_A PASS")
    }

    @Test fun b_countAsWatchedPercentIsConfigurable() {
        TrackThreshold.init(ctx); thresholdBefore = TrackThreshold.percent()
        TrackThreshold.set(ctx, TrackThreshold.DEFAULT)
        assertEquals(85, TrackThreshold.percent())
        assertFalse(TrackThreshold.reached(80_000, 100_000)); assertTrue(TrackThreshold.reached(85_000, 100_000))
        rule.setContent { MTPlayerTheme { TrackThresholdCard() } }
        wait("threshold card") { has("track_threshold_slider") }
        TrackThreshold.set(ctx, 70)
        assertEquals(70, TrackThreshold.percent())
        assertTrue("70 %: 75 % watched counts", TrackThreshold.reached(75_000, 100_000))
        TrackThreshold.init(ctx); assertEquals("kept", 70, TrackThreshold.percent())
        log("R39MAL_RESULT_B PASS")
    }
}
