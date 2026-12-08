/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.ContentUris
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.DefaultGlObjectsProvider
import androidx.media3.effect.GlShaderProgram
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.FrameBlend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * r46, owner queue:
 * - Q1 "Smooth Motion not working": on the emulator's GPU, the real FrameBlend pass turns a 24 fps (and 23.976 fps)
 *   source into evenly spaced 60 fps for a 60 Hz screen. Before: 72 frames a second (factor 3), 13.9 ms apart, which a
 *   60 Hz panel drops unevenly (judder).
 * - Q2 "permanent must show in the gallery and file manager": a Permanent episode download is in MediaStore under
 *   Movies/Yumeiro/<series>, the app copy is gone, its subtitles still play with it; an Offline one stays in the app.
 *
 * Log tag YuR46; GR46 lines are the evidence.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class GroupR46DeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.w("YuR46", s)

    private fun grey(v: Int) = Bitmap.createBitmap(IntArray(64 * 64) { (0xFF shl 24) or (v shl 16) or (v shl 8) or v }, 64, 64, Bitmap.Config.ARGB_8888)

    /** Output timestamps of the real pass for [count] frames at [fps] with a [hz] target. */
    private fun passOutput(fps: Double, hz: Float, count: Int = 49): List<Long> {
        val display = GlUtil.getDefaultEglDisplay()
        val egl = GlUtil.createEglContext(display)
        val surface = GlUtil.createFocusedPlaceholderEglSurface(egl, display)
        try {
            val provider: GlObjectsProvider = DefaultGlObjectsProvider(egl)
            val program = FrameBlend(hz, maxFactor = 5, strength = 1f).toGlShaderProgram(ctx, false)
            val out = ArrayList<Long>()
            program.setOutputListener(object : GlShaderProgram.OutputListener {
                override fun onOutputFrameAvailable(outputTexture: GlTextureInfo, presentationTimeUs: Long) {
                    out += presentationTimeUs; program.releaseOutputFrame(outputTexture)
                }
            })
            program.setInputListener(object : GlShaderProgram.InputListener {})
            val tex = listOf(GlUtil.createTexture(grey(90)), GlUtil.createTexture(grey(170)))
            for (i in 0 until count) {
                program.queueInputFrame(provider, provider.createBuffersForTexture(tex[i % 2], 64, 64), Math.round(i * 1_000_000.0 / fps))
            }
            android.opengl.GLES20.glFinish()
            program.release()
            return out
        } finally {
            GlUtil.destroyEglSurface(display, surface)
            GlUtil.destroyEglContext(display, egl)
        }
    }

    private fun assertEvenGrid(fps: Double, hz: Float) {
        val ts = passOutput(fps, hz)
        val gaps = ts.zipWithNext { a, b -> b - a }
        val step = 1_000_000.0 / hz
        val rate = (ts.size - 1) * 1e6 / (ts.last() - ts.first())
        log("GR46_MOTION ${fps}fps→${hz}Hz frames=${ts.size} rate=${"%.2f".format(rate)} gaps=${gaps.minOrNull()}..${gaps.maxOrNull()}")
        assertTrue("$fps fps: in-between frames were made (${ts.size})", ts.size > 100)
        assertTrue("$fps fps on $hz Hz: every frame one screen refresh apart (${gaps.minOrNull()}..${gaps.maxOrNull()} µs, want ${"%.0f".format(step)})",
            gaps.all { abs(it - step) <= 2.0 })
        assertEquals("$fps fps on $hz Hz: frames a second", hz.toDouble(), rate, 0.5)
    }

    @Test fun a_film24On60HzIsEven60() = assertEvenGrid(24.0, 60f)

    @Test fun b_ntsc23976On60HzIsEven60() = assertEvenGrid(23.976, 60f)

    private fun item(id: String, keep: Boolean) = OnlineDownloads.Item(
        id = id, title = "R46 Series", api = "R46", titleUrl = "r46://t", episodeLabel = "E1", posterUrl = null, posterHeaders = emptyMap(),
        url = "", isHls = false, headers = emptyMap(), fileName = "S01E01 Gallery $id.mp4", status = OnlineDownloads.Status.DONE,
        bytes = 1, total = 1, kind = OnlineDownloads.Kind.EPISODE, folder = "R46 Gallery Series", keep = keep, finishedAt = System.currentTimeMillis(),
    )

    @Test fun c_permanentDownloadIsInTheGalleryOfflineStays() {
        assumeTrue("MediaStore relative paths (Android 10+)", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val stamp = SystemClock.uptimeMillis().toString(36)
        val kept = item("p$stamp", keep = false)
        val offline = item("o$stamp", keep = false)
        OnlineDownloads.setItemsForTest(ctx, listOf(kept, offline))
        val files = listOf(kept, offline).map { OnlineDownloads.fileOf(ctx, it) }
        files.forEach { f -> inst.context.assets.open("clarity_mid_clip.mp4").use { i -> f.outputStream().use { i.copyTo(it) } } }
        val size = files[0].length()
        val sub = File(files[0].parentFile, files[0].nameWithoutExtension + ".English.vtt").apply { writeText("WEBVTT\n\n00:00.000 --> 00:01.000\nHi\n") }
        var uri: String? = null
        try {
            // The Downloads screen's Permanent switch.
            OnlineDownloads.setKeep(ctx, kept.id, true)
            val until = SystemClock.uptimeMillis() + 30_000
            while (OnlineDownloads.get(kept.id)?.publicUri == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(200)
            uri = OnlineDownloads.get(kept.id)?.publicUri
            log("GR46_DL permanent uri=$uri appFile=${files[0].exists()} offlineUri=${OnlineDownloads.get(offline.id)?.publicUri} offlineFile=${files[1].exists()}")
            assertNotNull("the Permanent download got a phone copy", uri)
            val parsed = android.net.Uri.parse(uri)
            // Gallery apps list MediaStore's video collection: it is there, finished (not pending), in Movies/Yumeiro/<series>.
            val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.IS_PENDING)
            val id = ContentUris.parseId(parsed)
            ctx.contentResolver.query(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), proj, "${MediaStore.MediaColumns._ID}=?", arrayOf(id.toString()), null).use { c ->
                assertTrue("in the video collection", c != null && c.moveToFirst())
                val name = c!!.getString(1); val path = c.getString(2); val bytes = c.getLong(3); val pending = c.getInt(4)
                log("GR46_DL mediastore name=$name path=$path size=$bytes (file $size) pending=$pending")
                assertEquals(kept.fileName, name)
                assertEquals("Movies/Yumeiro/R46 Gallery Series/", path)
                assertEquals("the whole file", size, bytes)
                assertEquals("finished, so the gallery shows it", 0, pending)
            }
            assertFalse("the app copy is gone (no space used twice)", files[0].exists())
            assertTrue("subtitles stay in the app folder", sub.exists())
            val saved = OnlineSession.savedLink(ctx, OnlineDownloads.get(kept.id)!!)
            assertEquals("it plays from the phone copy", uri, saved?.link?.url)
            assertEquals("with its subtitles", 1, saved?.subtitles?.size)
            // Offline stays private to the app (timer-managed).
            assertNull("Offline is not copied", OnlineDownloads.get(offline.id)?.publicUri)
            assertTrue("Offline file stays in the app", files[1].exists())
            log("GR46_DL_RESULT PASS")
        } finally {
            uri?.let { runCatching { ctx.contentResolver.delete(android.net.Uri.parse(it), null, null) } }
            files.forEach { OnlineDownloads.removeFiles(it) }
            OnlineDownloads.setItemsForTest(ctx, emptyList())
        }
    }
}
