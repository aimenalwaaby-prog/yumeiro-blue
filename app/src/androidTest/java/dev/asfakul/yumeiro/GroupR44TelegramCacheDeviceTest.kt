/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r44 N9 (owner: "telegram video keeps taking storage and never deletes; Hikari auto-deletes after closing the
 * video/app"). On the device's real cache folder: what a killed app left in TDLib's video folders (main and a second
 * profile) is deleted by the start purge while TDLib is closed, pictures stay. (Signing in to Telegram is not
 * possible on CI; the delete through TDLib after the player closes is covered in MANUAL_TESTS.) "GR44_TGCACHE PASS".
 */
@RunWith(AndroidJUnit4::class)
class GroupR44TelegramCacheDeviceTest {
    @Test fun leftoversGoAtStartPicturesStay() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(ctx.cacheDir, "tg")
        fun put(rel: String, n: Int) = File(root, rel).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(n)) }
        val videos = listOf(put("0/videos/gr44_a.mp4", 512 * 1024), put("p2/documents/gr44_b.mkv", 256 * 1024), put("0/temp/gr44_c", 4096))
        val pic = put("0/photos/gr44_p.jpg", 2048)
        TgAccounts.purgeLeftovers(ctx)
        val end = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < end && videos.any { it.exists() }) SystemClock.sleep(100)
        val left = videos.filter { it.exists() }.map { it.name }
        val pass = left.isEmpty() && pic.exists()
        val line = "videosLeft=$left pictureKept=${pic.exists()} session=${TgAccounts.openClient() != null}"
        Log.i("YuR44Tg", "GR44_TGCACHE ${if (pass) "PASS" else "FAIL"} $line")
        pic.delete()
        assertTrue(line, pass)
    }
}
