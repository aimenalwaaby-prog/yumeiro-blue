/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.repository.OfflineMediaRepository
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * R35 item 1 on a real device: the heart in Now Playing for a song that is not in the phone's music
 * library (the way YouTube Music, Telegram and shared songs play). Before the fix the like was saved
 * but the heart stayed empty and the song never reached Favorites.
 * Tap -> heart fills ("Remove from favorites"), the song is in the liked set and kept with its details;
 * a new store (restart) still lists it; tap again -> empty, removed. Log tag YuR35Fav.
 */
@RunWith(AndroidJUnit4::class)
class GroupR35MusicFavoriteDeviceTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(HangDumpRule()).around(StartupPermissionsRule()).around(compose)
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR35Fav", s)
    private fun has(tag: String) = runCatching { compose.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun desc(d: String) = runCatching { compose.onAllNodesWithContentDescription(d, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun vm() = ViewModelProvider(compose.activity)[MainViewModel::class.java]
    private var clip: android.net.Uri? = null

    @Before fun setUp() { FirstRun.toTabs(compose) }

    @After fun tearDown() {
        runCatching { compose.runOnUiThread { vm().stopPlayback() } }
        runCatching { compose.runOnUiThread { PlaybackSession.releaseNow() } }
        clip?.let { TestClip.remove(ctx, it, NAME) }
    }

    @Test fun heartFillsForASongOutsideTheLibrary() {
        runCatching { compose.waitUntil(20_000) { has("home_screen_root") } }
        assumeTrue("Home did not show", has("home_screen_root"))
        clip = TestClip.put(ctx, NAME, "yumeiro_test_clip.mp4")
        val song = AudioTrack(id = ID, title = "Yumeiro outside song", artist = "Yumeiro", album = "YouTube Music",
            durationMs = 12_000, uri = clip.toString())
        compose.runOnUiThread { vm().playTrack(song, listOf(song)) }
        compose.waitUntil(30_000) { has("now_playing_favorite_button") }
        assertTrue("not liked at the start", vm().playbackState.value.currentTrack?.isFavorite == false)

        compose.onNodeWithTag("now_playing_favorite_button", true).performClick()
        runCatching { compose.waitUntil(5_000) { vm().playbackState.value.currentTrack?.isFavorite == true } }
        compose.waitForIdle()
        val filled = vm().playbackState.value.currentTrack?.isFavorite == true
        val label = desc("Remove from favorites")
        val listed = vm().favoriteOutsideTracks.value.any { it.id == ID }
        log("R35FAV a_tap filled=$filled label=$label listed=$listed")
        assertTrue("heart did not fill after the tap", filled)
        assertTrue("heart label still says Add", label)
        assertTrue("song not in Favorites", listed)
        Thread.sleep(1_000) // saved with apply()
        val restored = runBlocking { OfflineMediaRepository(ctx).favoriteOutsideTracks.first() }.firstOrNull { it.id == ID }
        log("R35FAV b_restart restored=${restored?.uri}")
        assertTrue("liked song lost after a restart", restored?.uri == clip.toString())

        compose.onNodeWithTag("now_playing_favorite_button", true).performClick()
        runCatching { compose.waitUntil(5_000) { vm().playbackState.value.currentTrack?.isFavorite == false } }
        val off = vm().playbackState.value.currentTrack?.isFavorite == false && vm().favoriteOutsideTracks.value.none { it.id == ID }
        log("R35FAV c_untap off=$off")
        assertTrue("second tap did not remove the like", off)
    }

    companion object {
        const val NAME = "yumeiro_r35_fav_clip.mp4"
        const val ID = "yt:r35favtest"
    }
}
