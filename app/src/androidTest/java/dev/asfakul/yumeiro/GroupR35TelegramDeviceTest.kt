/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.stream.baseClientFor
import dev.asfakul.yumeiro.stream.local.ByteSource
import dev.asfakul.yumeiro.stream.local.LocalStreamServer
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R35 item 6 on a device: a Telegram start that takes longer than the shared client's 20 s read timeout (TDLib still
 * fetching the first part) now reaches the player through the loopback client instead of timing out and reopening.
 */
@RunWith(AndroidJUnit4::class)
class GroupR35TelegramDeviceTest {
    private class SlowStart(private val firstAfterMs: Long) : ByteSource {
        override val length = 64L * 1024
        override val mimeType = "video/mp4"
        @Volatile private var waited = false
        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
            if (position >= length) return -1
            if (!waited) { Thread.sleep(firstAfterMs); waited = true }
            val n = minOf(count.toLong(), length - position).toInt()
            for (i in 0 until n) buffer[offset + i] = ((position + i) % 251).toByte()
            return n
        }
    }

    @Test fun slowTelegramStartStillReachesThePlayer() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val url = LocalStreamServer.shared.publish(SlowStart(firstAfterMs = 23_000))
        try {
            val bytes = baseClientFor(url, ctx).newCall(Request.Builder().url(url).build()).execute().use { it.body!!.bytes() }
            assertEquals(64 * 1024, bytes.size)
            assertEquals(((64 * 1024 - 1) % 251).toByte(), bytes.last())
        } finally { LocalStreamServer.shared.unpublish(url) }
    }
}
