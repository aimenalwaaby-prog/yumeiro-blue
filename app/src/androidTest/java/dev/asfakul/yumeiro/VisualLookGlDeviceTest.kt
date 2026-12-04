/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import android.util.Log
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.VisualLook
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * R28 item 34: every Anime4K V2 visual preset on the emulator's real GL driver. Picture 64×64: left half orange
 * (200,60,40) with ±12 grain in a checkerboard, right half flat blue (40,90,200). Each look must compile and draw and
 * do what it says: Noir is grey, Neon is more saturated, Pixel makes uniform blocks, CRT draws scanlines on a flat
 * area, VHS moves colour, Clarity keeps the edge at least as steep with no halo. A timed loop reports ms per frame at
 * 1280×720. Log tag YuLooks; LOOKS_GL_RESULT PASS is the evidence.
 */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(UnstableApi::class)
class VisualLookGlDeviceTest {
    private val size = 64
    private val grain = 12
    private fun log(s: String) = Log.w("YuLooks", s)

    private fun input(x: Int, y: Int): IntArray =
        if (x < size / 2) { val g = if ((x + y) % 2 == 0) grain else -grain; intArrayOf(200 + g, 60 + g, 40 + g) } else intArrayOf(40, 90, 200)

    private fun <T> withGl(block: () -> T): T {
        val display = GlUtil.getDefaultEglDisplay()
        val context = GlUtil.createEglContext(display)
        GlUtil.createFocusedPlaceholderEglSurface(context, display)
        try { return block() } finally { GlUtil.destroyEglContext(display, context) }
    }

    /** [y][x] → rgb, top row first. */
    private fun render(look: VisualLook.Look, pixel: Int = 8, timeUs: Long = 1_000_000): Array<Array<IntArray>> = withGl {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) for (x in 0 until size) { val v = input(x, y); bmp.setPixel(x, y, Color.argb(255, v[0], v[1], v[2])) }
        val inTex = GlUtil.createTexture(bmp)
        val outTex = GlUtil.createTexture(size, size, false)
        val fbo = GlUtil.createFboForTexture(outTex)
        GlUtil.focusFramebufferUsingCurrentContext(fbo, size, size)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val program = VisualLook.Effect(look, pixel).toGlShaderProgram(ctx, false) as BaseGlShaderProgram
        program.configure(size, size)
        program.drawFrame(inTex, timeUs)
        GLES20.glFinish(); GlUtil.checkGlError()
        val buf = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, 0, size, size, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        program.release(); GlUtil.deleteFbo(fbo); GlUtil.deleteTexture(inTex); GlUtil.deleteTexture(outTex)
        Array(size) { r -> Array(size) { x -> val i = ((size - 1 - r) * size + x) * 4; IntArray(3) { c -> buf.get(i + c).toInt() and 0xff } } }
    }

    private fun msPerFrame(look: VisualLook.Look): Double = withGl {
        val w = 1280; val h = 720
        val inTex = GlUtil.createTexture(w, h, false)
        val outTex = GlUtil.createTexture(w, h, false)
        val fbo = GlUtil.createFboForTexture(outTex)
        GlUtil.focusFramebufferUsingCurrentContext(fbo, w, h)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val program = VisualLook.Effect(look).toGlShaderProgram(ctx, false) as BaseGlShaderProgram
        program.configure(w, h)
        repeat(5) { program.drawFrame(inTex, it * 33_333L) }; GLES20.glFinish()
        val frames = 60
        val t0 = System.nanoTime()
        repeat(frames) { program.drawFrame(inTex, it * 33_333L) }
        GLES20.glFinish()
        val ms = (System.nanoTime() - t0) / 1e6 / frames
        program.release(); GlUtil.deleteFbo(fbo); GlUtil.deleteTexture(inTex); GlUtil.deleteTexture(outTex)
        ms
    }

    private fun sat(c: IntArray) = c.max() - c.min()
    private fun lum(c: IntArray) = 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
    private fun meanDiff(img: Array<Array<IntArray>>): Double {
        var s = 0.0
        for (y in 0 until size) for (x in 0 until size) { val a = img[y][x]; val b = input(x, y); s += (0..2).sumOf { abs(a[it] - b[it]) } / 3.0 }
        return s / (size * size)
    }

    @Test fun everyLookRendersWhatItSays() {
        val report = StringBuilder()
        for (look in VisualLook.Look.entries.filter { it != VisualLook.Look.DEFAULT }) {
            val img = render(look)
            when (look) {
                VisualLook.Look.NOIR -> for (y in 0 until size) for (x in 0 until size) {
                    val c = img[y][x]; assertTrue("Noir not grey at $x,$y: ${c.toList()}", sat(c) <= 2)
                }
                VisualLook.Look.NEON -> {
                    val inS = (8 until 24).map { sat(input(it, 30)) }.average()
                    val outS = (8 until 24).map { sat(img[30][it]) }.average()
                    assertTrue("Neon saturation $outS > $inS", outS > inS + 10)
                }
                VisualLook.Look.PIXEL -> for (by in 0 until size / 8) for (bx in 0 until size / 8) {
                    val first = img[by * 8][bx * 8]
                    for (y in by * 8 until by * 8 + 8) for (x in bx * 8 until bx * 8 + 8)
                        assertTrue("Pixel block $bx,$by not uniform at $x,$y", (0..2).all { abs(img[y][x][it] - first[it]) <= 1 })
                }
                VisualLook.Look.CRT -> {
                    val col = (12 until 52).map { lum(img[it][48]) }
                    assertTrue("CRT scanlines on a flat area: ${col.min()}..${col.max()}", col.max() - col.min() > 12)
                }
                VisualLook.Look.VHS -> assertTrue("VHS changes the picture (${meanDiff(img)})", meanDiff(img) > 3)
                VisualLook.Look.CLARITY -> {
                    val row = img[30]
                    val inEdge = lum(input(32, 30)) - lum(input(31, 30))
                    val outEdge = lum(row[32]) - lum(row[31])
                    assertTrue("Clarity keeps the edge ($outEdge vs $inEdge)", abs(outEdge) >= abs(inEdge) - 2)
                    // No halo: the sharpened value is clamped to the local min/max ± 0.02, then the look's gentle tone
                    // curve (mix(o, smoothstep, 0.18)) runs, so the limit is that curve at the clamp (run 46238104837:
                    // 221 at the brightest grain, exactly tone(212/255 + 0.02)).
                    fun tone(v: Double): Double { val o = v.coerceIn(0.0, 1.0); return o + 0.18 * (o * o * (3 - 2 * o) - o) }
                    val lo = minOf(200 - grain, 40, 60 - grain, 40 - grain).coerceAtLeast(0); val hi = 212
                    val loT = (tone(lo / 255.0 - 0.02) * 255).toInt() - 3; val hiT = (tone(hi / 255.0 + 0.02) * 255).toInt() + 3
                    for (y in 0 until size) for (x in 0 until size) for (c in 0..2) {
                        assertTrue("Clarity halo at $x,$y ch$c: ${img[y][x][c]} not in $loT..$hiT", img[y][x][c] in loT..hiT)
                    }
                    // The flat blue half stays flat.
                    for (x in listOf(44, 52, 60)) assertTrue("Clarity flat x=$x ${row[x].toList()}", (0..2).all { abs(row[x][it] - input(x, 30)[it]) <= 8 })
                }
                else -> Unit
            }
            val ms = msPerFrame(look)
            report.append("${look.name} taps=${look.taps} diff=${"%.1f".format(meanDiff(img))} ms720p=${"%.2f".format(ms)}; ")
            log("${look.name} diff=${meanDiff(img)} ms720p=$ms")
        }
        // VHS moves with time (tracking band / noise), so it is not a frozen overlay.
        val a = render(VisualLook.Look.VHS, timeUs = 1_000_000); val b = render(VisualLook.Look.VHS, timeUs = 4_000_000)
        var moved = 0
        for (y in 0 until size) for (x in 0 until size) if ((0..2).any { abs(a[y][x][it] - b[y][x][it]) > 3 }) moved++
        assertTrue("VHS changes over time ($moved px)", moved > size * size / 20)
        // Pixel size is a real control: at 16 px the blocks are 16 wide (two 8-px neighbours share one colour).
        val p16 = render(VisualLook.Look.PIXEL, pixel = 16)
        for (by in 0 until size / 16) for (bx in 0 until size / 16) {
            val first = p16[by * 16][bx * 16]
            for (y in by * 16 until by * 16 + 16) for (x in bx * 16 until bx * 16 + 16)
                assertTrue("Pixel 16 block $bx,$by not uniform at $x,$y", (0..2).all { abs(p16[y][x][it] - first[it]) <= 1 })
        }
        log("LOOKS_GL_RESULT PASS $report")
    }
}
