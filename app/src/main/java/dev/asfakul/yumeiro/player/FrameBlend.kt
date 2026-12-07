package dev.asfakul.yumeiro.player

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * r41 item 61: the player half of the Yumeiro Fluid Motion Engine — frame interpolation for low-frame-rate video
 * (24 / 25 / 30 fps anime) on fast screens.
 *
 * What it is, honestly: motion-gated frame blending, not motion-compensated interpolation (MEMC). Between two real
 * frames it outputs (n − 1) in-between frames at evenly spaced timestamps. Each in-between pixel is a blend of the
 * two real frames, but only where they are close; where a pixel changes a lot (fast motion, scene cuts) it keeps the
 * nearest real frame, so there is no double image. Intensity scales how much of the blend is used, so Low keeps the
 * cartoon cadence and High is the smoothest. Off by default (no "soap-opera" look unless asked for).
 *
 * The factor n is worked out from the real frame spacing on every frame: n = round(target Hz × frame duration),
 * capped by [maxFactor]. A seek, gap or new stream (> 100 ms between frames) outputs the frame alone.
 *
 * Own implementation of Media3's public [GlShaderProgram] contract (Apache-2.0 API, no code copied).
 */
@OptIn(UnstableApi::class)
class FrameBlend(
    /** Output rate to reach (the screen's refresh rate or the picked 60 / 120 fps). */
    val targetHz: Float,
    /** Highest factor (2 = one in-between frame). */
    val maxFactor: Int,
    /** 0..1: how much of the blend is used (Low 0.35, Medium 0.65, High 1). */
    val strength: Float,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(this, useHdr)

    companion object {
        /** Pure: how many output frames per real frame for a frame spacing of [frameUs]. */
        fun factor(targetHz: Float, frameUs: Long, maxFactor: Int): Int {
            if (frameUs <= 0 || frameUs > MAX_GAP_US || targetHz <= 0f) return 1
            return (targetHz * frameUs / 1_000_000f).roundToInt().coerceIn(1, maxFactor.coerceIn(1, 5))
        }

        /** Pure: the in-between timestamps between [prevUs] and [curUs] for factor [n] (empty for n = 1). */
        fun inBetween(prevUs: Long, curUs: Long, n: Int): List<Long> =
            if (n <= 1) emptyList() else (1 until n).map { prevUs + (curUs - prevUs) * it / n }

        const val MAX_GAP_US = 100_000L

        /** Frames output by every live pass since the process started (real + in-between); for the device test. */
        @Volatile var outputFrames = 0L
        @Volatile var blendedFrames = 0L
    }

    @OptIn(UnstableApi::class)
    private class Program(private val fx: FrameBlend, private val hdr: Boolean) : GlShaderProgram {
        private var inputListener: GlShaderProgram.InputListener = object : GlShaderProgram.InputListener {}
        private var outputListener: GlShaderProgram.OutputListener = object : GlShaderProgram.OutputListener {}
        private var errorListener: GlShaderProgram.ErrorListener = GlShaderProgram.ErrorListener { }
        private var errorExecutor: Executor = Executor { it.run() }

        private val gl: GlProgram = try {
            GlProgram(VERTEX, FRAGMENT).apply {
                setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            }
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }

        private var width = 0; private var height = 0
        private val outputs = ArrayList<GlTextureInfo>()
        private val free = ArrayDeque<GlTextureInfo>()
        private var prev: GlTextureInfo? = null
        private var hasPrev = false
        private var lastPts = C.TIME_UNSET
        private var held: GlTextureInfo? = null
        private var heldPts = 0L
        /** (blend position 0..1, timestamp); 1 = the real frame. */
        private val jobs = ArrayDeque<Pair<Float, Long>>()
        private var endPending = false
        private var draining = false

        override fun setInputListener(inputListener: GlShaderProgram.InputListener) {
            this.inputListener = inputListener
            inputListener.onReadyToAcceptInputFrame()
        }

        override fun setOutputListener(outputListener: GlShaderProgram.OutputListener) { this.outputListener = outputListener }

        override fun setErrorListener(executor: Executor, errorListener: GlShaderProgram.ErrorListener) {
            errorExecutor = executor; this.errorListener = errorListener
        }

        override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
            try {
                ensureTextures(glObjectsProvider, inputTexture.width, inputTexture.height)
                held = inputTexture; heldPts = presentationTimeUs
                // HDR frames pass through untouched (the blend works on SDR values).
                val n = if (hdr || !hasPrev || lastPts == C.TIME_UNSET) 1
                    else factor(fx.targetHz, presentationTimeUs - lastPts, if (HeatGuard.allowGpuUpscale(HeatGuard.level.value)) fx.maxFactor else 1)
                inBetween(lastPts, presentationTimeUs, n).forEachIndexed { i, ts -> jobs.addLast((i + 1).toFloat() / n to ts) }
                jobs.addLast(1f to presentationTimeUs)
                drain()
            } catch (e: Exception) { fail(e, presentationTimeUs) }
        }

        override fun releaseOutputFrame(outputTexture: GlTextureInfo) {
            try {
                if (outputTexture.width != width || outputTexture.height != height) {
                    // A frame of the old size came back after a size change: replace it.
                    outputs.remove(outputTexture); outputTexture.release()
                } else free.addLast(outputTexture)
                drain()
            } catch (e: Exception) { fail(e, C.TIME_UNSET) }
        }

        override fun signalEndOfCurrentInputStream() {
            hasPrev = false; lastPts = C.TIME_UNSET
            if (held == null && jobs.isEmpty()) outputListener.onCurrentOutputStreamEnded() else endPending = true
        }

        override fun flush() {
            jobs.clear(); held = null; hasPrev = false; lastPts = C.TIME_UNSET; endPending = false
            free.clear(); outputs.filter { it.width == width && it.height == height }.forEach { free.addLast(it) }
            inputListener.onFlush()
            inputListener.onReadyToAcceptInputFrame()
        }

        override fun release() {
            try {
                gl.delete()
                outputs.forEach { it.release() }; outputs.clear(); free.clear()
                prev?.release(); prev = null
            } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        }

        private fun ensureTextures(p: GlObjectsProvider, w: Int, h: Int) {
            if (w == width && h == height && prev != null) return
            free.forEach { outputs.remove(it); it.release() }; free.clear()
            prev?.release()
            width = w; height = h
            prev = p.createBuffersForTexture(GlUtil.createTexture(w, h, false), w, h)
            hasPrev = false
            repeat(POOL - outputs.size) {
                val t = p.createBuffersForTexture(GlUtil.createTexture(w, h, false), w, h)
                outputs += t; free.addLast(t)
            }
        }

        private fun drain() {
            if (draining) return
            draining = true
            try {
                while (true) {
                    val input = held ?: break
                    if (jobs.isNotEmpty()) {
                        val out = free.removeFirstOrNull() ?: break
                        val (t, ts) = jobs.removeFirst()
                        draw(out, input, t, fx.strength)
                        outputFrames++; if (t < 1f) blendedFrames++
                        outputListener.onOutputFrameAvailable(out, ts)
                        continue
                    }
                    // Every output for this frame is out: keep a copy as the next "previous" and hand the input back.
                    prev?.let { draw(it, input, 1f, 0f) }
                    hasPrev = true; lastPts = heldPts; held = null
                    inputListener.onInputFrameProcessed(input)
                    inputListener.onReadyToAcceptInputFrame()
                    if (endPending) { endPending = false; outputListener.onCurrentOutputStreamEnded() }
                    break
                }
            } finally { draining = false }
        }

        private fun draw(target: GlTextureInfo, cur: GlTextureInfo, t: Float, strength: Float) {
            GlUtil.focusFramebufferUsingCurrentContext(target.fboId, target.width, target.height)
            GlUtil.clearFocusedBuffers()
            gl.use()
            gl.setSamplerTexIdUniform("uCur", cur.texId, 0)
            gl.setSamplerTexIdUniform("uPrev", (if (t < 1f) prev?.texId else null) ?: cur.texId, 1)
            gl.setFloatUniform("uT", t)
            gl.setFloatUniform("uStrength", strength.coerceIn(0f, 1f))
            gl.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        }

        private fun fail(e: Exception, ptsUs: Long) {
            val ex = e as? VideoFrameProcessingException ?: VideoFrameProcessingException(e, ptsUs)
            errorExecutor.execute { errorListener.onError(ex) }
        }

        companion object { const val POOL = 3 }
    }
}

private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

/* uT = position between the previous (0) and current (1) real frame; 1 copies the current frame. The blend is used
 * only where the two frames are close (gate), so moving edges and cuts keep the nearest real frame (no ghosting). */
private const val FRAGMENT = """
precision mediump float;
uniform sampler2D uCur;
uniform sampler2D uPrev;
uniform float uT;
uniform float uStrength;
varying vec2 vTexSamplingCoord;
void main() {
  vec4 c = texture2D(uCur, vTexSamplingCoord);
  if (uT >= 0.999) { gl_FragColor = c; return; }
  vec4 p = texture2D(uPrev, vTexSamplingCoord);
  vec3 d3 = abs(c.rgb - p.rgb);
  float d = max(max(d3.r, d3.g), d3.b);
  float gate = 1.0 - smoothstep(0.10, 0.40, d);
  vec4 near = uT < 0.5 ? p : c;
  gl_FragColor = mix(near, mix(p, c, uT), uStrength * gate);
}
"""
