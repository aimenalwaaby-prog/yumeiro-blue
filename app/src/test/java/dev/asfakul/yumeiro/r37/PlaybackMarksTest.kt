/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.anime.AniSkip
import dev.asfakul.yumeiro.online.anime.AnimeSync
import dev.asfakul.yumeiro.player.SeekMarks
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.screens.online.SkipButton
import dev.asfakul.yumeiro.ui.screens.online.seekMarksOf
import dev.asfakul.yumeiro.ui.screens.video.PlayerHandle
import dev.asfakul.yumeiro.ui.screens.video.VideoPlayerBottomBar
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.flow.MutableStateFlow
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
 * r37 items 13 (intro / outro marks on the seek bar), 14 (one auto-skip switch for every title) and 15 (watched
 * once the end credits start).
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class PlaybackMarksTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    private val detail = OnlineDetail(
        "Demo", "https://x/t", "T", OnlineKind.SERIES, "TvSeries", null, null, emptyMap(), null, 2020,
        emptyList(), null, null, null, null, emptyMap(), emptyMap(), emptyList(),
    )
    private val ep = OnlineEpisode("ep-1", null, 1, 1, null, null, 24)
    private val len = 1_440_000L
    private val intro = AniSkip.Segment(AniSkip.Kind.INTRO, 60_000, 150_000, len)
    private val outro = AniSkip.Segment(AniSkip.Kind.OUTRO, 1_300_000, 1_390_000, len)

    @Suppress("UNCHECKED_CAST")
    private fun putSkips(key: String, segs: List<AniSkip.Segment>) {
        val f = AnimeSync::class.java.getDeclaredField("_skips").apply { isAccessible = true }
        (f.get(AnimeSync) as MutableStateFlow<AnimeSync.Skips?>).value = AnimeSync.Skips(key, segs)
    }

    @Before fun clean() {
        // A file path kept from an earlier test's app would point at a removed folder: start from this app's.
        OnlineHistory.unloadForTests()
        Privacy.setIncognito(ctx, false); OnlineHistory.clear(ctx); SeekMarks.clear()
        OnlineSettings.setSkipIntro(ctx, true)
    }
    @After fun after() { SeekMarks.clear(); putSkips("", emptyList()) }

    // ---- item 13 ----

    @Test fun marksArePartsOfTheVideo() {
        val m = SeekMarks.Mark(SeekMarks.Kind.INTRO, 60_000, 150_000)
        val (s, e) = SeekMarks.span(m, 600_000)!!
        assertEquals(0.1f, s, 0.0001f); assertEquals(0.25f, e, 0.0001f)
        assertNull("unknown length", SeekMarks.span(m, 1L))
        assertNull("empty stretch", SeekMarks.span(SeekMarks.Mark(SeekMarks.Kind.OUTRO, 9, 9), 600_000))
        assertEquals(1f, SeekMarks.span(SeekMarks.Mark(SeekMarks.Kind.OUTRO, 500_000, 900_000), 600_000)!!.second, 0f)
        assertEquals(listOf(SeekMarks.Kind.INTRO, SeekMarks.Kind.OUTRO, SeekMarks.Kind.RECAP),
            seekMarksOf(listOf(intro, outro, AniSkip.Segment(AniSkip.Kind.RECAP, 0, 30_000))).map { it.kind })
        assertEquals(SeekMarks.Kind.INTRO, seekMarksOf(listOf(intro.copy(kind = AniSkip.Kind.MIXED_INTRO)))[0].kind)
        assertEquals(SeekMarks.Kind.OUTRO, seekMarksOf(listOf(outro.copy(kind = AniSkip.Kind.MIXED_OUTRO)))[0].kind)
    }

    @Test fun theSeekBarDrawsTheMarksOnlyWhileThereAreSome() {
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxSize()) {
                    VideoPlayerBottomBar(currentPositionMs = 10_000, durationMs = len, sliderProgress = 0f, isUserSeeking = false,
                        onSeekProgressChange = {}, onSeekProgressFinish = {})
                }
            }
        }
        rule.waitForIdle()
        assertTrue(has("video_seekbar")); assertFalse("no times: plain bar", has("video_seek_marks"))
        SeekMarks.set(seekMarksOf(listOf(intro, outro)))
        rule.waitForIdle()
        assertTrue("times known: marked bar", has("video_seek_marks"))
        SeekMarks.clear(); rule.waitForIdle()
        assertFalse(has("video_seek_marks"))
    }

    @Test fun theOnlinePlayerSetsAndClearsTheMarks() {
        putSkips("k1", listOf(intro, outro))
        val shown = androidx.compose.runtime.mutableStateOf(true)
        val handle = PlayerHandle(positionMs = { 5_000L }, durationMs = { len }, seekTo = {})
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { if (shown.value) SkipButton(handle) } } }
        rule.waitUntil(5_000) { SeekMarks.marks.value.size == 2 }
        assertEquals(listOf(60_000L to 150_000L, 1_300_000L to 1_390_000L), SeekMarks.marks.value.map { it.startMs to it.endMs })
        shown.value = false
        rule.waitForIdle()
        assertTrue("player gone: marks gone", SeekMarks.marks.value.isEmpty())
    }

    // ---- item 14 ----

    @Test fun autoSkipJumpsOverTimesFromAnotherCutWithUndo() {
        OnlineSettings.setAutoSkip(ctx, true)
        // Submitted for a cut 90 s longer: before r37 this only showed a button.
        putSkips("k2", listOf(intro.copy(episodeLengthMs = len + 90_000)))
        var pos = 70_000L
        val seeks = ArrayList<Long>()
        val handle = PlayerHandle(positionMs = { pos }, durationMs = { len }, seekTo = { seeks += it; pos = it })
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { SkipButton(handle) } } }
        rule.waitUntil(5_000) { seeks.isNotEmpty() }
        assertEquals(150_000L, seeks.first())
        rule.waitUntil(5_000) { has("online_skip_undo") }
        assertFalse("skipped by itself: no Skip button", has("online_skip"))
        rule.onAllNodesWithTag("app_message_action", true).onFirst().performClick()
        rule.waitForIdle()
        assertEquals("Undo goes back to the start", 60_000L, seeks.last())
        rule.waitUntil(3_000) { !has("online_skip_undo") }
        // Undone: not skipped again while the user watches it.
        rule.mainClock.advanceTimeBy(2_000); rule.waitForIdle()
        assertEquals(2, seeks.size)
    }

    @Test fun autoSkipOfFittingTimesLeavesNoNote() {
        OnlineSettings.setAutoSkip(ctx, true)
        putSkips("k3", listOf(intro))
        var pos = 70_000L
        val seeks = ArrayList<Long>()
        val handle = PlayerHandle(positionMs = { pos }, durationMs = { len }, seekTo = { seeks += it; pos = it })
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { SkipButton(handle) } } }
        rule.waitUntil(5_000) { seeks.isNotEmpty() }
        assertEquals(150_000L, seeks.first())
        rule.waitForIdle()
        assertFalse(has("online_skip_undo")); assertFalse(has("online_skip"))
    }

    @Test fun autoSkipOffShowsTheButton() {
        OnlineSettings.setAutoSkip(ctx, false)
        putSkips("k4", listOf(intro))
        val seeks = ArrayList<Long>()
        val handle = PlayerHandle(positionMs = { 70_000L }, durationMs = { len }, seekTo = { seeks += it })
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { SkipButton(handle) } } }
        rule.waitUntil(5_000) { has("online_skip") }
        assertTrue(seeks.isEmpty())
        OnlineSettings.setAutoSkip(ctx, true)
    }

    // ---- item 15 ----

    @Test fun watchedWhereTheCreditsStart() {
        assertEquals(1_300_000L, AnimeSync.watchedAt(listOf(intro, outro), len))
        assertNull("no credits known", AnimeSync.watchedAt(listOf(intro), len))
        assertNull("a song mid-episode is not the end", AnimeSync.watchedAt(listOf(outro.copy(startMs = 500_000)), len))
        assertNull("length unknown", AnimeSync.watchedAt(listOf(outro), 0))
    }

    @Test fun playingToTheCreditsMarksTheEpisodeWatched() {
        // 1 300 s of 1 440 s is 90 %: below the old 92 % mark, so this episode stayed unwatched before r37.
        OnlineHistory.record(ctx, detail, "", ep, 1_305_000, len, watchedAtMs = 1_300_000)
        val p = OnlineHistory.progressOf("Demo", "ep-1")!!
        assertTrue(p.done); assertTrue(p.finished)
        // Without known credits the usual mark applies.
        OnlineHistory.record(ctx, detail, "", ep, 1_305_000, len)
        assertFalse(OnlineHistory.progressOf("Demo", "ep-1")!!.finished)
        // Before the credits: not watched.
        OnlineHistory.record(ctx, detail, "", ep, 1_200_000, len, watchedAtMs = 1_300_000)
        assertFalse(OnlineHistory.progressOf("Demo", "ep-1")!!.finished)
    }

    @Test fun theWatchedMarkSurvivesARestart() {
        OnlineHistory.record(ctx, detail, "", ep, 1_305_000, len, watchedAtMs = 1_300_000)
        OnlineHistory.flush()
        OnlineHistory.unloadForTests()
        OnlineHistory.ensureLoaded(ctx)
        assertTrue(OnlineHistory.progressOf("Demo", "ep-1")!!.done)
    }
}
