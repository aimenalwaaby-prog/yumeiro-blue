/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * r37 item 23 on a real device (phone and TV): a network stream loads far ahead instead of stopping at 50 s, writes
 * nothing to storage, the next video starts on a cleared player, and closing frees the player.
 * The stream is a 49-minute MP4 (yumeiro_skip_2950.mp4) served over HTTP from the test.
 */
@RunWith(AndroidJUnit4::class)
class StreamBufferDeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val server = MockWebServer()
    private val served = AtomicLong()
    private lateinit var clip: ByteArray

    @Before fun start() {
        clip = inst.context.assets.open("yumeiro_skip_2950.mp4").use { it.readBytes() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.getHeader("Range")?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
                val body = clip.copyOfRange(range.coerceIn(0, clip.size), clip.size)
                served.addAndGet(body.size.toLong())
                val r = MockResponse().setHeader("Content-Type", "video/mp4").setHeader("Accept-Ranges", "bytes")
                    .setBody(Buffer().write(body)).throttleBody(64 * 1024, 100, java.util.concurrent.TimeUnit.MILLISECONDS)
                return if (range > 0) r.setResponseCode(206).setHeader("Content-Range", "bytes $range-${clip.size - 1}/${clip.size}") else r
            }
        }
        server.start()
        inst.runOnMainSync { PlaybackSession.releaseNow() }
    }

    @After fun stop() { inst.runOnMainSync { PlaybackSession.releaseNow() }; server.shutdown() }

    private fun <T> main(block: () -> T): T { var v: T? = null; inst.runOnMainSync { v = block() }; @Suppress("UNCHECKED_CAST") return v as T }

    private fun storageBytes(): Long = listOfNotNull(ctx.filesDir, ctx.cacheDir, ctx.noBackupFilesDir, ctx.externalCacheDir, ctx.getExternalFilesDir(null))
        .distinctBy { it.absolutePath }.sumOf { d -> d.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (ok()) return true; SystemClock.sleep(200) }
        return ok()
    }

    @Test fun streamLoadsFarAheadInMemoryOnlyAndTheNextVideoStartsCleared() {
        val url = server.url("/show/ep1.mp4").toString()
        val before = storageBytes()
        val lease = main { PlaybackSession.acquire(ctx, "r37-buffer-1", url) }
        val loadingStops = mutableListOf<Long>()
        main {
            lease.player.addListener(object : Player.Listener {
                override fun onIsLoadingChanged(isLoading: Boolean) {
                    if (!isLoading) loadingStops += lease.player.bufferedPosition - lease.player.currentPosition
                }
            })
            StreamMediaFactory.setMedia(lease.player, url, title = "Buffer test")
            lease.player.prepare(); lease.player.playWhenReady = true
        }
        assertTrue("plays", waitFor(30_000) { main { lease.player.isPlaying } })
        // The old policy stopped at 50 s ahead and waited for the buffer to drain under 20 s.
        val far = waitFor(40_000) { main { lease.player.bufferedPosition - lease.player.currentPosition } >= 300_000 }
        val ahead = main { lease.player.bufferedPosition - lease.player.currentPosition }
        Log.i("YuBufferTest", "ahead=${ahead}ms stops=$loadingStops served=${served.get()}")
        assertTrue("loads far ahead (ahead $ahead ms, loading stopped at $loadingStops)", far)
        assertTrue("loading never paused with under 5 min ahead: $loadingStops", loadingStops.none { it in 1 until 300_000 })
        val written = storageBytes() - before
        assertTrue("streamed ${served.get()} bytes, nothing to storage (grew $written bytes)", served.get() > 300_000 && written < 128 * 1024)

        // Next episode: the same player, already stopped and emptied before the new media goes in.
        val next = main { PlaybackSession.acquire(ctx, "r37-buffer-2", server.url("/show/ep2.mp4").toString()) }
        main {
            assertTrue(next.player === lease.player)
            assertEquals("old items cleared", 0, next.player.mediaItemCount)
            assertEquals("old buffer gone", Player.STATE_IDLE, next.player.playbackState)
            assertEquals(0L, next.player.totalBufferedDuration)
        }
        // Closing: freed after the short grace.
        main { PlaybackSession.detach(next) }
        assertTrue("player released after close", waitFor(PlaybackSession.GRACE_MS + PlaybackSession.STOP_TO_RELEASE_MS + 3_000) { main { PlaybackSession.alive } == 0 })
    }
}
