/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.SampleGuardExtractorsFactory
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * r34 item 8 on a real device: the OOM on downloaded media (2.4.0-beta.8, Redmi Note 8: a 257 MB buffer in
 * ExoPlayer:Playback).
 *
 * The file is a real 60 s H.264 + AAC MP4 (`seek_plain60.mp4`) damaged the way broken downloads are: its sample
 * table claims the first audio frame is 100 MB, and 100 MB of padding follow at the end, so the extractor really
 * reads that "frame". It is played in the app's own player from the downloads folder, as a person opens it.
 *
 * Before the fix the player swallowed the whole 100 MB "frame" into the heap (or froze with a full buffer, or
 * asked the decoder for a 100 MB input buffer). Now: memory stays flat, the broken frame is skipped and the video
 * keeps playing.
 */
@RunWith(AndroidJUnit4::class)
class GroupR34DamagedFileDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private var file: File? = null
    private fun log(s: String) = Log.i(TAG, s)

    @After fun tearDown() {
        rule.runOnUiThread { runCatching { vm().closeVideoPlayer() } }
        file?.delete()
    }

    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]

    private class Box(val type: String, val start: Int, val header: Int, val end: Int)

    /** Child boxes of [from, to) in [b]. */
    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>()
        var p = from
        while (p + 8 <= to) {
            var size = ByteBuffer.wrap(b, p, 4).int.toLong() and 0xffffffffL
            var header = 8
            if (size == 1L) { size = ByteBuffer.wrap(b, p + 8, 8).long; header = 16 } else if (size == 0L) size = (to - p).toLong()
            require(size >= header && p + size <= to) { "bad box at $p" }
            out += Box(String(b, p + 4, 4, Charsets.US_ASCII), p, header, (p + size).toInt())
            p += size.toInt()
        }
        return out
    }

    private fun child(b: ByteArray, parent: Box, type: String, skip: Int = 0): Box? =
        boxes(b, parent.start + parent.header + skip, parent.end).firstOrNull { it.type == type }

    /**
     * Writes the damaged copy: the first AAC frame's stsz entry becomes [claim] bytes and a `free` box of that size
     * is added at the end, so the claimed bytes really exist in the file.
     */
    private fun damagedCopy(dest: File, claim: Int): Long {
        val b = inst.context.assets.open("seek_plain60.mp4").use { it.readBytes() }
        val moov = boxes(b, 0, b.size).first { it.type == "moov" }
        val soun = boxes(b, moov.start + 8, moov.end).filter { it.type == "trak" }.first { trak ->
            val hdlr = child(b, child(b, trak, "mdia")!!, "hdlr")!!
            String(b, hdlr.start + 16, 4, Charsets.US_ASCII) == "soun"
        }
        val stbl = child(b, child(b, child(b, soun, "mdia")!!, "minf")!!, "stbl")!!
        val stsz = child(b, stbl, "stsz")!!
        require(ByteBuffer.wrap(b, stsz.start + 12, 4).int == 0) { "audio track has one fixed sample size" }
        val stco = child(b, stbl, "stco")
        val co64 = child(b, stbl, "co64")
        val firstAudio = when {
            stco != null -> (ByteBuffer.wrap(b, stco.start + 16, 4).int.toLong() and 0xffffffffL)
            co64 != null -> ByteBuffer.wrap(b, co64.start + 16, 8).long
            else -> error("no chunk offsets")
        }
        ByteBuffer.wrap(b, stsz.start + 20, 4).putInt(claim) // entry 0
        dest.parentFile?.mkdirs()
        dest.outputStream().use { it.write(b) }
        // 100 MB padding after the media, so the claimed frame is read for real.
        RandomAccessFile(dest, "rw").use { raf ->
            val pad = claim.toLong() + 1024 * 1024
            raf.seek(raf.length())
            raf.writeInt(0); raf.writeBytes("free")
            raf.setLength(raf.length() + pad - 8)
            raf.seek(raf.length() - pad); raf.writeInt(pad.toInt())
        }
        return firstAudio
    }

    private fun used(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }

    @Test fun aDamagedDownloadPlaysWithoutAMemorySpike() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Downloads")
        val f = File(dir, "r34_damaged_${System.currentTimeMillis()}.mp4").also { file = it }
        val at = damagedCopy(f, CLAIM)
        Runtime.getRuntime().gc(); Thread.sleep(300)
        val base = used()
        val trimmedBefore = SampleGuardExtractorsFactory.trimmed.get()
        log("file=${f.length()} firstAudio@$at base=${base / MB} MB max=${Runtime.getRuntime().maxMemory() / MB} MB")

        val peakBytes = java.util.concurrent.atomic.AtomicLong(base)
        val sampling = java.util.concurrent.atomic.AtomicBoolean(true)
        val sampler = Thread {
            while (sampling.get()) { peakBytes.accumulateAndGet(used(), ::maxOf); Thread.sleep(50) }
        }.apply { isDaemon = true; start() }

        val item = VideoItem(id = "r34-damaged", title = "Damaged download", durationMs = 60_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
        rule.runOnUiThread { vm().playVideo(item) }
        var pos = -1L
        var error: String? = null
        // Waiting through the rule lets the screen compose (the player only opens while the test syncs with it).
        runCatching {
            rule.waitUntil(90_000L) {
                inst.runOnMainSync {
                    val p = PlaybackSession.playerForTest
                    pos = p?.currentPosition ?: -1L
                    error = p?.playerError?.let { "${it.errorCodeName}: ${it.cause?.javaClass?.simpleName} ${it.cause?.message}" }
                }
                error != null || pos >= PLAYED_MS
            }
        }
        sampling.set(false); sampler.join(1_000)
        val peak = peakBytes.get()
        val trimmed = SampleGuardExtractorsFactory.trimmed.get() - trimmedBefore
        val spike = (peak - base) / MB
        val line = "pos=$pos error=$error spikeMb=$spike trimmed=$trimmed"
        log(line)
        assertTrue("player failed on the damaged file: $line", error == null)
        assertTrue("video did not keep playing past the broken frame: $line", pos >= PLAYED_MS)
        assertTrue("heap grew by $spike MB for one broken frame: $line", spike < SPIKE_LIMIT_MB)
        assertTrue("the broken frame was not caught: $line", trimmed >= 1)
        log("RESULT PASS")
    }

    private companion object {
        const val TAG = "GR34_DAMAGED"
        const val MB = 1024L * 1024L
        const val CLAIM = 100 * 1024 * 1024
        const val PLAYED_MS = 5_000L
        /**
         * A 100 MB frame in the heap is the bug. The app's own feed loading moves the heap by up to ~36 MB in the
         * same window (fail-before run 47442935228, before the player opened), so the line sits between the two.
         */
        const val SPIKE_LIMIT_MB = 80L
    }
}
