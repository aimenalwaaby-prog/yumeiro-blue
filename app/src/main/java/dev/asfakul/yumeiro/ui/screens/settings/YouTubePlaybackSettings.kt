/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.youtube.YtPrefs

/** r34 items 26 + 27: Settings → YouTube → Playback and Downloads. */
@Composable
fun YouTubePlaybackSettings() {
    val context = LocalContext.current
    remember(context) { YtPrefs.init(context); 0 }
    val autoNext by YtPrefs.autoNext.collectAsState()
    val background by YtPrefs.background.collectAsState()
    val codec by YtPrefs.codec.collectAsState()
    val rate by YtPrefs.audioRate.collectAsState()
    val audioFormat by YtPrefs.audioFormat.collectAsState()
    Column(Modifier.fillMaxWidth().testTag("yt_settings_playback")) {
        Label(tr(R.string.yt_set_playback, "Playback"))
        SettingsCard {
            SettingsToggleRow(
                tr(R.string.yt_set_autonext, "Autoplay next"),
                tr(R.string.yt_set_autonext_line, "When a video ends, the first Up next video starts after a short countdown"),
                autoNext, { YtPrefs.setAutoNext(context, it) }, "yt_set_autonext",
            )
            SettingsDivider()
            SettingsToggleRow(
                tr(R.string.yt_set_background, "Keep playing in the background"),
                tr(R.string.yt_set_background_line, "Keep YouTube videos playing with the screen off or in other apps, with controls in the notification"),
                background, { YtPrefs.setBackground(context, it) }, "yt_set_background",
            )
        }
        Spacer(Modifier.height(14.dp))
        Label(tr(R.string.yt_set_downloads, "Downloads"))
        SettingsCard {
            Chips(
                tr(R.string.yt_set_codec, "Video codec"),
                tr(R.string.yt_set_codec_line, "Used when the video offers it; otherwise the best other codec. Auto: H.264 first, it plays everywhere"),
                YtDownloadOptions.Codec.entries.map { it.name to if (it == YtDownloadOptions.Codec.AUTO) tr(R.string.yt_set_auto, "Auto") else it.label },
                codec.name, "yt_set_codec",
            ) { YtPrefs.setCodec(context, YtDownloadOptions.Codec.from(it)) }
            SettingsDivider()
            Chips(
                tr(R.string.yt_set_audio_rate, "Audio sample rate"),
                tr(R.string.yt_set_audio_rate_line, "For videos and audio-only downloads. Auto: the highest the video offers"),
                YtPrefs.RATES.map { it.toString() to (YtPrefs.rateLabel(it) ?: tr(R.string.yt_set_auto, "Auto")) },
                rate.toString(), "yt_set_rate",
            ) { YtPrefs.setAudioRate(context, it.toIntOrNull() ?: 0) }
            SettingsDivider()
            // r37 item 28: the audio format of audio-only downloads and playlist batches.
            Chips(
                tr(R.string.yt_set_audio_format, "Audio format"),
                tr(R.string.yt_set_audio_format_line, "For audio-only downloads and playlists. M4A (AAC) plays everywhere; WebM (Opus) is smaller at the same quality. Auto: M4A when offered"),
                YtDownloadOptions.AudioFormat.entries.map { it.name to if (it == YtDownloadOptions.AudioFormat.AUTO) tr(R.string.yt_set_auto, "Auto") else it.label },
                audioFormat.name, "yt_set_audio_format",
            ) { YtPrefs.setAudioFormat(context, YtDownloadOptions.AudioFormat.from(it)) }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = TextTertiary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: String, line: String, options: List<Pair<String, String>>, value: String, tag: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag(tag)) {
        Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(line, color = TextTertiary, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, label) ->
                val pad = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                val m = Modifier.heightIn(min = 40.dp).testTag("${tag}_$v")
                if (v == value) Button(onClick = { onPick(v) }, shape = yuRound(16), contentPadding = pad, modifier = m,
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) { Text(label, fontSize = 13.sp, maxLines = 1) }
                else GlassOutlinedButton(onClick = { onPick(v) }, shape = yuRound(16), contentPadding = pad, modifier = m) { Text(label, fontSize = 13.sp, maxLines = 1) }
            }
        }
    }
}
