/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r34 items 26 + 27: Settings → YouTube.
 *  - Autoplay next: when a YouTube video ends, the first "Up next" video starts after the usual countdown.
 *  - Background play: a YouTube video keeps playing (sound) when Yumeiro goes to the background.
 *  - Downloads: preferred video codec and audio sample rate (Auto = the best the video offers).
 */
object YtPrefs {
    private const val PREFS = "yt_prefs"
    private val _autoNext = MutableStateFlow(true)
    val autoNext: StateFlow<Boolean> = _autoNext.asStateFlow()
    private val _background = MutableStateFlow(false)
    val background: StateFlow<Boolean> = _background.asStateFlow()
    private val _codec = MutableStateFlow(YtDownloadOptions.Codec.AUTO)
    val codec: StateFlow<YtDownloadOptions.Codec> = _codec.asStateFlow()
    private val _audioRate = MutableStateFlow(0)
    /** Hz; 0 = Auto (highest). */
    val audioRate: StateFlow<Int> = _audioRate.asStateFlow()
    private val _audioFormat = MutableStateFlow(YtDownloadOptions.AudioFormat.AUTO)
    /** r37 item 28: M4A (AAC) or WebM (Opus) for downloads; Auto = M4A when offered. */
    val audioFormat: StateFlow<YtDownloadOptions.AudioFormat> = _audioFormat.asStateFlow()
    @Volatile private var loaded = false

    /** Sample rates offered in Settings (0 = Auto). YouTube serves 48 kHz (Opus, some AAC), 44.1 kHz and 22.05 kHz. */
    val RATES = listOf(0, 48_000, 44_100, 22_050)

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _autoNext.value = p.getBoolean("auto_next", true)
        _background.value = p.getBoolean("background", false)
        _codec.value = YtDownloadOptions.Codec.from(p.getString("codec", null))
        _audioRate.value = p.getInt("audio_rate", 0).takeIf { it in RATES } ?: 0
        _audioFormat.value = YtDownloadOptions.AudioFormat.from(p.getString("audio_format", null))
    }

    fun setAutoNext(c: Context, v: Boolean) { _autoNext.value = v; edit(c) { putBoolean("auto_next", v) } }
    fun setBackground(c: Context, v: Boolean) { _background.value = v; edit(c) { putBoolean("background", v) } }
    fun setCodec(c: Context, v: YtDownloadOptions.Codec) { _codec.value = v; edit(c) { putString("codec", v.name) } }
    fun setAudioRate(c: Context, v: Int) { _audioRate.value = v; edit(c) { putInt("audio_rate", v) } }
    fun setAudioFormat(c: Context, v: YtDownloadOptions.AudioFormat) { _audioFormat.value = v; edit(c) { putString("audio_format", v.name) } }

    /** What the downloader uses now. */
    fun downloadPref(): YtDownloadOptions.Pref = YtDownloadOptions.Pref(_codec.value, _audioRate.value, _audioFormat.value)

    /** What the download popup shows as a fact ("VP9 · 48 kHz"); null when both are Auto. */
    fun downloadSummary(): String? = listOfNotNull(
        _codec.value.takeIf { it != YtDownloadOptions.Codec.AUTO }?.label,
        rateLabel(_audioRate.value),
        _audioFormat.value.takeIf { it != YtDownloadOptions.AudioFormat.AUTO }?.label,
    ).joinToString(" · ").ifBlank { null }

    private inline fun edit(c: Context, f: android.content.SharedPreferences.Editor.() -> Unit) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(f).apply()

    /** 48000 → "48 kHz", 44100 → "44.1 kHz", 22050 → "22.05 kHz"; 0 → null (Auto). */
    fun rateLabel(hz: Int): String? = when {
        hz <= 0 -> null
        hz % 1000 == 0 -> "${hz / 1000} kHz"
        hz % 100 == 0 -> String.format(java.util.Locale.US, "%.1f kHz", hz / 1000.0)
        else -> String.format(java.util.Locale.US, "%.2f kHz", hz / 1000.0)
    }
}

