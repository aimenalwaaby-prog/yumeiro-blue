/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Audio
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.AudioFormat
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Pref
import dev.asfakul.yumeiro.ui.screens.settings.YouTubePlaybackSettings
import dev.asfakul.yumeiro.ui.screens.youtube.YtPullRefresh
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.youtube.YtPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 item 28: YouTube and YouTube Music had no way to refresh (feeds were cached and the For-you stream only
 * appended); pulling down now loads them fresh. Settings → YouTube gains a dedicated audio format for downloads.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YtRefreshAudioFormatTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val audios = listOf(
        Audio(140, 128_000, "m4a", "mp4a.40.2", 5_000_000, sampleRate = 44_100),
        Audio(251, 160_000, "webm", "opus", 6_000_000, sampleRate = 48_000),
    )

    @Test fun opusAskedForComesFirst() {
        val auto = YtDownloadOptions.build(emptyList(), audios, 36, Pref()).filter { it.audioOnly }
        assertEquals("Auto keeps the highest rate first", 251, auto.first().audioItag)
        val m4a = YtDownloadOptions.build(emptyList(), audios, 36, Pref(audioFormat = AudioFormat.M4A)).filter { it.audioOnly }
        assertEquals(140, m4a.first().audioItag); assertTrue(m4a.first().preferred)
        val opus = YtDownloadOptions.build(emptyList(), audios, 36, Pref(audioFormat = AudioFormat.OPUS)).filter { it.audioOnly }
        assertEquals("webm", opus.first().container); assertTrue(opus.first().preferred)
        // Playlist batches: the container follows the setting.
        val plain = YtDownloadOptions.build(emptyList(), audios, 36, Pref()).filter { it.audioOnly }
        assertEquals(251, YtDownloadOptions.bestAudio(plain.reversed(), AudioFormat.OPUS)!!.audioItag)
        assertEquals("webm", YtDownloadOptions.autoAudioChoice(AudioFormat.OPUS).container)
        assertEquals("m4a", YtDownloadOptions.autoAudioChoice(AudioFormat.AUTO).container)
    }

    @Test fun settingsChipSavesTheFormat() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent { MTPlayerTheme { androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) { YouTubePlaybackSettings() } } }
        rule.onNodeWithTag("yt_set_audio_format_OPUS").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(AudioFormat.OPUS, YtPrefs.audioFormat.value)
        assertEquals(AudioFormat.OPUS, YtPrefs.downloadPref().audioFormat)
        assertEquals("OPUS", ctx.getSharedPreferences("yt_prefs", Context.MODE_PRIVATE).getString("audio_format", null))
        rule.onNodeWithTag("yt_set_audio_format_AUTO").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(AudioFormat.AUTO, YtPrefs.audioFormat.value)
    }

    @Test fun pullingDownRefreshes() {
        var asked = 0
        rule.setContent {
            MTPlayerTheme {
                YtPullRefresh(refreshing = false, onRefresh = { asked++ }, tag = "yt_refresh_box") {
                    LazyColumn(Modifier.fillMaxSize().testTag("yt_refresh_list")) { items(30) { Text("Row $it") } }
                }
            }
        }
        rule.onNodeWithTag("yt_refresh_list").performTouchInput { swipeDown(startY = top + 10f, endY = bottom, durationMillis = 400) }
        rule.waitForIdle()
        assertEquals(1, asked)
    }
}
