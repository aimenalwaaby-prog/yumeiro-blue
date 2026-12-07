/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * r37 item 17: finds a video that plays without sound, so the online player can move to the next source.
 *
 * Two signs: the stream has no audio track at all, or its decoded audio stays digital silence for the first
 * [SILENT_MS] of playback. [Meter] sits first in the audio sink (before the compressor); it only reads the
 * samples and passes them on unchanged. Encoded passthrough (TV / Atmos receivers) never reaches it, so there
 * nothing is judged. The volume and mute are applied after it, so a muted player is never "silent".
 */
object SilenceWatch {
    /** Digital silence this long from the start of a link = a silent source. */
    const val SILENT_MS = 12_000L
    /** No audio track this long after the first frame = a source without sound. */
    const val NO_TRACK_MS = 3_000L
    /** Peak level that counts as sound (about -66 dBFS; real silence in a mix is far below a quiet scene). */
    const val LOUD = 0.0005f

    enum class Verdict { NO_AUDIO_TRACK, SILENT }

    @Volatile private var heardFrames = 0L
    @Volatile private var rate = 0
    @Volatile private var loud = false

    /** A new link starts: forget what was heard. */
    fun reset() { heardFrames = 0; loud = false }

    val heardMs: Long get() = rate.takeIf { it > 0 }?.let { heardFrames * 1000 / it } ?: 0L
    val heardSound: Boolean get() = loud

    /** Pure: what the signs say (null = plays with sound, or too early to tell). */
    fun decide(firstFrame: Boolean, audioTracks: Int, positionMs: Long, heardMs: Long, loud: Boolean): Verdict? = when {
        !firstFrame -> null
        audioTracks == 0 && positionMs >= NO_TRACK_MS -> Verdict.NO_AUDIO_TRACK
        audioTracks > 0 && !loud && heardMs >= SILENT_MS -> Verdict.SILENT
        else -> null
    }

    /** The next link to try after a silent one (video links only, not tried yet). Pure. */
    fun nextLink(links: List<dev.asfakul.yumeiro.online.OnlineLink>, current: Int, failed: Set<String>): Int? =
        links.indices.firstOrNull { it != current && links[it].url !in failed && !links[it].audioOnly }

    /** Pure: the loudest sample of [n] samples (16-bit or float PCM) is sound. */
    internal fun anyLoud(buf: ByteBuffer, float: Boolean): Boolean {
        val b = buf.duplicate().order(ByteOrder.nativeOrder())
        if (float) { while (b.remaining() >= 4) if (abs(b.getFloat()) > LOUD) return true }
        else { val min = (LOUD * 32768f).toInt().coerceAtLeast(1); while (b.remaining() >= 2) if (abs(b.getShort().toInt()) > min) return true }
        return false
    }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    class Meter : BaseAudioProcessor() {
        private var float = false
        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            val enc = inputAudioFormat.encoding
            if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) return AudioProcessor.AudioFormat.NOT_SET
            float = enc == C.ENCODING_PCM_FLOAT
            rate = inputAudioFormat.sampleRate
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val size = inputBuffer.remaining()
            if (size == 0) return
            // Only until the first sound: after that the samples are just passed on.
            if (!loud) {
                if (anyLoud(inputBuffer, float)) loud = true
                val ch = inputAudioFormat.channelCount.coerceAtLeast(1)
                heardFrames += size / ((if (float) 4 else 2) * ch)
            }
            val out = replaceOutputBuffer(size)
            out.put(inputBuffer)
            out.flip()
        }
    }
}
