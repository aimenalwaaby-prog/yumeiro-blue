/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.SilenceWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** r37 item 17: a source without sound is found (no audio track / silence) and the next link is picked. */
class SilenceWatchTest {
    @Before fun setUp() = SilenceWatch.reset()

    private fun pcm16(samples: ShortArray): ByteBuffer {
        val b = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
        samples.forEach { b.putShort(it) }
        b.flip(); return b
    }

    private fun meter(): SilenceWatch.Meter = SilenceWatch.Meter().apply {
        configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)); flush()
    }

    private fun feed(m: SilenceWatch.Meter, seconds: Int, value: Short) {
        // 100 ms buffers of stereo 48 kHz.
        repeat(seconds * 10) {
            val input = pcm16(ShortArray(4_800 * 2) { value })
            val n = input.remaining()
            m.queueInput(input)
            val out = m.output
            assertEquals("samples are passed on unchanged", n, out.remaining())
            if (n >= 2) assertEquals(value, out.duplicate().order(ByteOrder.nativeOrder()).getShort())
        }
    }

    @Test fun digitalSilenceFromTheStartIsASilentSource() {
        val m = meter()
        feed(m, 13, 0)
        assertTrue(SilenceWatch.heardMs >= SilenceWatch.SILENT_MS)
        assertFalse(SilenceWatch.heardSound)
        assertEquals(SilenceWatch.Verdict.SILENT, SilenceWatch.decide(true, 1, 13_000, SilenceWatch.heardMs, SilenceWatch.heardSound))
    }

    @Test fun quietButRealSoundIsNotSilent() {
        val m = meter()
        feed(m, 2, 0)
        feed(m, 1, 40) // about -58 dBFS: a quiet room, not digital silence
        feed(m, 12, 0)
        assertTrue(SilenceWatch.heardSound)
        assertNull(SilenceWatch.decide(true, 1, 15_000, SilenceWatch.heardMs, SilenceWatch.heardSound))
    }

    @Test fun tooEarlyToTell() {
        val m = meter()
        feed(m, 5, 0)
        assertNull(SilenceWatch.decide(true, 1, 5_000, SilenceWatch.heardMs, SilenceWatch.heardSound))
    }

    @Test fun noAudioTrackAfterTheFirstFrames() {
        assertNull(SilenceWatch.decide(false, 0, 9_000, 0, false))
        assertNull(SilenceWatch.decide(true, 0, 1_000, 0, false))
        assertEquals(SilenceWatch.Verdict.NO_AUDIO_TRACK, SilenceWatch.decide(true, 0, 3_500, 0, false))
        // Passthrough (Atmos receiver) never reaches the meter: with an audio track nothing is judged.
        assertNull(SilenceWatch.decide(true, 2, 60_000, 0, false))
    }

    @Test fun floatPcmIsMeasuredToo() {
        val b = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder())
        repeat(3) { b.putFloat(0f) }; b.putFloat(0.01f); b.flip()
        assertTrue(SilenceWatch.anyLoud(b, true))
        assertEquals("the buffer is not consumed", 16, b.remaining())
        val z = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()); repeat(4) { z.putFloat(0f) }; z.flip()
        assertFalse(SilenceWatch.anyLoud(z, true))
    }

    @Test fun encodedAudioIsNotMetered() {
        val m = SilenceWatch.Meter()
        val f = m.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_E_AC3))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, f)
        assertFalse(m.isActive)
    }

    @Test fun resetForgetsTheLastLink() {
        val m = meter()
        feed(m, 1, 1_000)
        assertTrue(SilenceWatch.heardSound)
        SilenceWatch.reset()
        assertFalse(SilenceWatch.heardSound)
        assertEquals(0L, SilenceWatch.heardMs)
    }

    private fun link(n: Int, url: String = "https://cdn.example/$n.m3u8") =
        OnlineLink("L$n", "src", url, null, 1080, url.endsWith(".m3u8"), false, emptyMap())

    @Test fun nextLinkSkipsTriedAndAudioOnlyLinks() {
        val links = listOf(link(0), link(1, "https://cdn.example/track.mp3"), link(2), link(3))
        assertEquals(2, OnlineSession.silentNext(links, 0, setOf(links[0].url)))
        assertEquals(3, OnlineSession.silentNext(links, 0, setOf(links[0].url, links[2].url)))
        assertEquals(0, OnlineSession.silentNext(links, 2, setOf(links[2].url)))
        assertNull(OnlineSession.silentNext(links, 3, links.map { it.url }.toSet()))
    }
}
