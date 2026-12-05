/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.player.StartWatch
import dev.asfakul.yumeiro.stream.baseClientFor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * R35 item 6: a Telegram video sat on "Reading video details…", then "Still loading — reopening the video".
 * The download now starts on Play, the loopback stream has its own client that waits as long as the source,
 * and the start watch counts bytes still arriving, so it never restarts a start that is moving.
 */
class R35TelegramInstantPlayTest {
    @Test fun playStartsTheDownloadBeforeThePlayerReads() {
        val asked = CopyOnWriteArrayList<Long>()
        val td = FakeTd { req ->
            if (req.type() == "downloadFile") {
                asked += req["offset"]!!.jsonPrimitive.long
                listOf(JsonObject(tdObject("file") { put("id", 9); put("size", 1_000_000L) } as JsonObject + ("@extra" to req["@extra"]!!)))
            } else emptyList()
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        val src = TdFileSource(client, 9, 1_000_000L, "video/mp4", window = TdFileSource.PLAY_WINDOW)
        src.warm()
        val until = System.currentTimeMillis() + 3_000
        while (asked.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
        assertEquals("TDLib is asked for the start right away", listOf(0L), asked.toList())
        src.warm()
        assertEquals("a second warm asks nothing", 1, asked.size)
    }

    @Test fun loopbackStreamHasItsOwnPatientClient() {
        val c = baseClientFor("http://127.0.0.1:40123/s/abc", null)
        assertNotSame("not the shared client (its 32 slots fill with poster loads)", NetworkClient.get(null), c)
        assertTrue("waits longer than the Telegram source (25 s): ${c.readTimeoutMillis}", c.readTimeoutMillis > 25_000)
        assertEquals(java.net.Proxy.NO_PROXY, c.proxy)
        assertTrue("other links keep the shared client", baseClientFor("https://example.com/v.mp4", null) === NetworkClient.get(null))
    }

    @Test fun startWatchWaitsWhileTelegramBytesArrive() {
        val w = StartWatch.forStream(loopback = true)
        var served = 0L
        repeat(60) {
            served += 200_000
            val v = w.tick(firstFrame = false, failed = false, counting = true, bufferedMs = StartWatch.progress(0L, served, true))
            assertEquals("gave up after ${w.waitedMs} ms while bytes were arriving", StartWatch.Verdict.WAIT, v)
        }
        val dead = StartWatch.forStream(loopback = true)
        var verdict = StartWatch.Verdict.WAIT
        repeat(20) { if (verdict == StartWatch.Verdict.WAIT) verdict = dead.tick(false, false, true, StartWatch.progress(0L, 5_000L, true)) }
        assertEquals("nothing arriving still gets the reopen", StartWatch.Verdict.GIVE_UP, verdict)
    }
}
