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
import kotlin.math.roundToLong

/**
 * r41 item 61, r42 rework: the player half of the Yumeiro Fluid Motion Engine, frame interpolation for low-frame-rate
 * video (24 / 25 / 30 fps anime) on fast screens.
 *
 * r41 blended the two real frames only where they were already alike and kept the nearest real frame wherever
 * something moved, so the moving parts (the only parts smoothing is for) still jumped at 24 fps: the owner saw no
 * difference. r42 is motion-compensated (MEMC-style), all on the GPU, per pair of real frames:
 *
 * 1. both frames are reduced to a small grey copy (about 384 px wide);
 * 2. a block search finds, for every 8 × 8 block, the shift that best maps the previous frame onto the current one
 *    (±[SEARCH] small pixels, a small bias towards no motion so flat areas stay still) and how good that match is;
 * 3. each in-between frame at time t samples the previous frame moved forward by t of the shift and the current one
 *    moved back by the rest, and mixes them by t. Where the match is poor or the two moved samples disagree
 *    (occlusions, cuts, motion past the search) it shows the nearest real frame, moved, so there is no double image.
 *
 * Intensity is how far an in-between frame travels from the nearest real frame towards its true time: High is the
 * full in-between, Low keeps most of the cartoon cadence. Off by default (no "soap-opera" look unless asked for).
 * Own implementation of Media3's public [GlShaderProgram] contract (Apache-2.0 API, no code copied); the method is
 * textbook block matching, written for this pass.
 *
 * The factor n is worked out from the real frame spacing on every frame: n = round(target Hz × frame duration),
 * capped by [maxFactor]. A seek, gap or new stream (> 100 ms between frames) outputs the frame alone.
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
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = try {
        Program(this, useHdr).also { android.util.Log.i("YuFrameBlend", "pass ready target=$targetHz hdr=$useHdr") }
    } catch (e: Exception) { android.util.Log.w("YuFrameBlend", "pass failed: ${e.message}", e); throw e }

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

        /**
         * Pure (r46, owner: "smooth motion not working"): the output frames for one real frame at [curUs] after the
         * previous one at [prevUs], placed on the screen's own grid (multiples of 1 / [targetHz] from [originUs], the
         * first frame after a seek). Each pair is (blend position 0..1, timestamp); 1 = the real frame.
         *
         * The old rule (n = round(Hz × spacing)) gave 24 fps on a 60 Hz screen n = 3, so 72 frames a second went to a
         * 60 Hz panel: the sink dropped every sixth one and motion stuttered, which looked like no smoothing at all.
         * On the grid, 24 → 60 is exactly 60 evenly spaced frames (a real frame shows only where it falls on the
         * grid), 24 → 120 and 30 → 60 stay as before (every real frame kept). A source already near the target
         * (spacing under 1.5 grid steps), a seek or a gap, or [maxFactor] 1, gives the real frame alone.
         */
        fun gridSteps(originUs: Long, prevUs: Long, curUs: Long, targetHz: Float, maxFactor: Int): List<Pair<Float, Long>> {
            val span = curUs - prevUs
            val alone = listOf(1f to curUs)
            if (span <= 0 || span > MAX_GAP_US || targetHz <= 0f || maxFactor <= 1) return alone
            val period = 1_000_000.0 / targetHz
            if (span < period * 1.5) return alone
            val tol = period * 0.15
            val out = ArrayList<Pair<Float, Long>>(6)
            var k = kotlin.math.floor((prevUs - originUs + tol) / period).toLong() + 1
            while (true) {
                val g = originUs + k * period
                if (g > curUs + tol) break
                // A real frame within 15 % of a grid step shows on the grid step (at most 2.5 ms at 60 Hz), so a
                // 23.976 fps source keeps even spacing too.
                if (kotlin.math.abs(g - curUs) <= tol) { out += 1f to g.roundToLong(); break }
                out += ((g - prevUs) / span).toFloat().coerceIn(0.01f, 0.99f) to g.roundToLong()
                k++
            }
            if (out.isEmpty()) return alone
            // More frames than allowed (a cap from heat, or a very slow source): the even split, capped.
            // A source a hair slower than the grid (23.976 on 120) now and then needs one extra frame to catch up;
            // that is allowed while the nominal ratio is within the cap.
            val cap = maxFactor.coerceIn(1, 5)
            if (out.size > cap + 1 || (out.size > cap && span / period > cap + 0.5)) {
                val n = factor(targetHz, span, maxFactor)
                return inBetween(prevUs, curUs, n).mapIndexed { i, ts -> (i + 1).toFloat() / n to ts } + alone
            }
            return out
        }

        /** Width of the grey copy the motion search runs on. */
        const val SMALL_W = 384
        /** Block size (small pixels) and search reach (± small pixels) of the motion search. */
        const val BLOCK = 8
        const val SEARCH = 6

        /** Pure: the small copy's size for a [w] × [h] frame (never wider than the frame). */
        fun smallSize(w: Int, h: Int): Pair<Int, Int> {
            val sw = minOf(w, SMALL_W).coerceAtLeast(1)
            return sw to (h.toLong() * sw / w.coerceAtLeast(1)).toInt().coerceAtLeast(1)
        }

        /** Pure: the time an in-between frame at [t] shows once [strength] is applied (1 = t itself, 0 = the nearest real frame). */
        fun travel(t: Float, strength: Float): Float {
            val near = if (t < 0.5f) 0f else 1f
            return near + (t - near) * strength.coerceIn(0f, 1f)
        }

        /** Frames output by every live pass since the process started (real + in-between); for the device test. */
        @Volatile var outputFrames = 0L
        @Volatile var blendedFrames = 0L
        /** Whether the last pass kept the motion search (false once its own timing showed the GPU can't afford it). */
        @Volatile var searchOn = true
        /** Whether the last pass has timed its search at least once (the guard has decided). */
        @Volatile var searchDecided = false

        /**
         * Pure: the search guard. [ms] is one timed search (GPU finished), [ema] the running average, [budgetMs] the
         * share of a frame the search may take. Off at once when one search is far over (a GPU that can't run it at
         * all), or when the average stays over the budget.
         */
        fun keepSearch(ms: Float, ema: Float, budgetMs: Float, samples: Int): Boolean =
            !(ms > budgetMs * 4f || (samples >= 4 && ema > budgetMs))

        /** Pure: the share of one output frame at [targetHz] the motion search may use (ms). */
        fun searchBudgetMs(targetHz: Float): Float = 1000f / targetHz.coerceAtLeast(1f) * 0.5f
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

        private fun program(frag: String) = try {
            GlProgram(VERTEX, frag).apply {
                setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            }
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        private val down: GlProgram = program(DOWNSCALE)
        private val search: GlProgram = program(SEARCH_FRAG)
        /** In-between frames without motion (no search this frame, or the search is off on this GPU): two taps. */
        private val blend: GlProgram = program(BLEND_FRAG)

        private var width = 0; private var height = 0
        private var sw = 0; private var sh = 0; private var bw = 0; private var bh = 0
        private var smallCur: GlTextureInfo? = null
        private var smallPrev: GlTextureInfo? = null
        private var motion: GlTextureInfo? = null
        /** Whether [motion] holds the search for the frame being drawn now. */
        private var motionReady = false
        private val outputs = ArrayList<GlTextureInfo>()
        private val free = ArrayDeque<GlTextureInfo>()
        private var prev: GlTextureInfo? = null
        private var hasPrev = false
        private var lastPts = C.TIME_UNSET
        /** r46: where the output grid starts (the first frame after a seek or a new stream). */
        private var originUs = 0L
        private var held: GlTextureInfo? = null
        private var heldPts = 0L
        /** (blend position 0..1, timestamp); 1 = the real frame. */
        private val jobs = ArrayDeque<Pair<Float, Long>>()
        private var endPending = false
        private var draining = false
        /** Self-timing of the search: off for this pass when the GPU can't keep up (then the plain blend runs). */
        private var searchHere = true
        private var timed = 0
        private var seen = 0
        private var ema = 0f
        init { searchOn = true; searchDecided = false }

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
                val first = hdr || !hasPrev || lastPts == C.TIME_UNSET
                if (first) originUs = presentationTimeUs
                // r46: output times on the screen's grid (see gridSteps), not a whole factor per real frame.
                val steps = if (first) listOf(1f to presentationTimeUs)
                    else gridSteps(originUs, lastPts, presentationTimeUs, fx.targetHz, if (HeatGuard.allowGpuUpscale(HeatGuard.level.value)) fx.maxFactor else 1)
                val wanted = steps.any { it.first < 1f }
                // The grey copy of every frame (cheap); the search only when in-between frames are wanted.
                motionReady = if (searchHere) { downscale(inputTexture); wanted && timedSearch() } else false
                steps.forEach { jobs.addLast(it) }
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
                gl.delete(); down.delete(); search.delete(); blend.delete()
                listOfNotNull(smallCur, smallPrev, motion).forEach { it.release() }; smallCur = null; smallPrev = null; motion = null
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
            listOfNotNull(smallCur, smallPrev, motion).forEach { it.release() }
            smallSize(w, h).let { (a, b) -> sw = a; sh = b }
            bw = (sw + BLOCK - 1) / BLOCK; bh = (sh + BLOCK - 1) / BLOCK
            smallCur = p.createBuffersForTexture(GlUtil.createTexture(sw, sh, false), sw, sh)
            smallPrev = p.createBuffersForTexture(GlUtil.createTexture(sw, sh, false), sw, sh)
            motion = p.createBuffersForTexture(GlUtil.createTexture(bw, bh, false), bw, bh)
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
                    // This frame's grey copy is the next search's "previous".
                    val c = smallCur; smallCur = smallPrev; smallPrev = c
                    hasPrev = true; lastPts = heldPts; held = null
                    inputListener.onInputFrameProcessed(input)
                    inputListener.onReadyToAcceptInputFrame()
                    if (endPending) { endPending = false; outputListener.onCurrentOutputStreamEnded() }
                    break
                }
            } finally { draining = false }
        }

        private fun downscale(input: GlTextureInfo) {
            val out = smallCur ?: return
            GlUtil.focusFramebufferUsingCurrentContext(out.fboId, out.width, out.height)
            down.use()
            down.setSamplerTexIdUniform("uTex", input.texId, 0)
            down.setFloatsUniform("uTexel", floatArrayOf(1f / input.width, 1f / input.height))
            down.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        }

        /**
         * The search, timed on the first frames and then every 30th (glFinish only then): the first frame is skipped
         * (shader compile), then [keepSearch] decides. Off = the blend without motion (what ran before r42).
         */
        private fun timedSearch(): Boolean {
            seen++
            val time = seen in 2..9 || seen % 30 == 0
            if (!time) return searchMotion()
            GLES20.glFinish()
            val t0 = System.nanoTime()
            val ok = searchMotion()
            GLES20.glFinish()
            val ms = (System.nanoTime() - t0) / 1e6f
            timed++
            ema = if (timed == 1) ms else ema * 0.7f + ms * 0.3f
            val budget = searchBudgetMs(fx.targetHz)
            if (!keepSearch(ms, ema, budget, timed)) {
                searchHere = false; searchOn = false
                android.util.Log.i("YuFrameBlend", "motion search off: ${"%.1f".format(ms)} ms (avg ${"%.1f".format(ema)}, budget ${"%.1f".format(budget)})")
            } else if (timed == 1) android.util.Log.i("YuFrameBlend", "motion search on: ${"%.1f".format(ms)} ms (budget ${"%.1f".format(budget)})")
            searchDecided = true
            return ok && searchHere
        }

        /** The block search between the previous and the current grey copy; false when there is nothing to search. */
        private fun searchMotion(): Boolean {
            val out = motion ?: return false; val a = smallPrev ?: return false; val b = smallCur ?: return false
            GlUtil.focusFramebufferUsingCurrentContext(out.fboId, out.width, out.height)
            search.use()
            search.setSamplerTexIdUniform("uCurS", b.texId, 0)
            search.setSamplerTexIdUniform("uPrevS", a.texId, 1)
            search.setFloatsUniform("uSmall", floatArrayOf(sw.toFloat(), sh.toFloat()))
            search.setFloatsUniform("uBlocks", floatArrayOf(bw.toFloat(), bh.toFloat()))
            search.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
            return true
        }

        private fun draw(target: GlTextureInfo, cur: GlTextureInfo, t: Float, strength: Float) {
            GlUtil.focusFramebufferUsingCurrentContext(target.fboId, target.width, target.height)
            GlUtil.clearFocusedBuffers()
            val mc = t < 1f && motionReady
            val pv = prev
            if (t < 1f && !mc && pv != null) {
                blend.use()
                blend.setSamplerTexIdUniform("uCur", cur.texId, 0)
                blend.setSamplerTexIdUniform("uPrev", pv.texId, 1)
                blend.setFloatUniform("uT", t)
                blend.setFloatUniform("uTravel", travel(t, strength))
                blend.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
                return
            }
            gl.use()
            gl.setSamplerTexIdUniform("uCur", cur.texId, 0)
            gl.setSamplerTexIdUniform("uPrev", (if (t < 1f) prev?.texId else null) ?: cur.texId, 1)
            gl.setSamplerTexIdUniform("uMotion", (if (mc) motion?.texId else null) ?: cur.texId, 2)
            gl.setFloatUniform("uT", t)
            gl.setFloatUniform("uTravel", travel(t, strength))
            gl.setFloatUniform("uHasMotion", if (mc) 1f else 0f)
            gl.setFloatsUniform("uReach", floatArrayOf((SEARCH + 1f) / sw.coerceAtLeast(1), (SEARCH + 1f) / sh.coerceAtLeast(1)))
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

/* A grey copy: four taps around the pixel (a light box filter), Rec. 709 luma in r. */
private const val DOWNSCALE = """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uTexel;
varying vec2 vTexSamplingCoord;
void main() {
  vec2 o = uTexel * 1.5;
  vec3 c = texture2D(uTex, vTexSamplingCoord + vec2(-o.x, -o.y)).rgb + texture2D(uTex, vTexSamplingCoord + vec2(o.x, -o.y)).rgb
         + texture2D(uTex, vTexSamplingCoord + vec2(-o.x, o.y)).rgb + texture2D(uTex, vTexSamplingCoord + vec2(o.x, o.y)).rgb;
  float y = dot(c * 0.25, vec3(0.2126, 0.7152, 0.0722));
  gl_FragColor = vec4(y, y, y, 1.0);
}
"""

/* One fragment per 8 x 8 block: the shift v (small pixels, |v| <= 6) with cur(x) ~ prev(x - v), by the sum of absolute
 * differences over 16 samples of the block. A small cost per pixel of shift keeps flat areas still. Out: r, g = v
 * mapped to 0..1 over +-7, b = how poor the best match is (0 good, 1 bad), a = 1. */
private const val SEARCH_FRAG = """
precision highp float;
uniform sampler2D uCurS;
uniform sampler2D uPrevS;
uniform vec2 uSmall;
uniform vec2 uBlocks;
varying vec2 vTexSamplingCoord;
void main() {
  vec2 px = 1.0 / uSmall;
  vec2 centre = (floor(vTexSamplingCoord * uBlocks) + 0.5) * 8.0;
  float cur[16];
  for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) {
    vec2 q = (centre + vec2(float(i) * 2.0 - 3.0, float(j) * 2.0 - 3.0)) * px;
    cur[j * 4 + i] = texture2D(uCurS, q).r;
  }
  float best = 1e9; vec2 bv = vec2(0.0);
  for (int dy = -6; dy <= 6; dy++) for (int dx = -6; dx <= 6; dx++) {
    vec2 v = vec2(float(dx), float(dy));
    float sad = 0.0;
    for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) {
      vec2 q = (centre + vec2(float(i) * 2.0 - 3.0, float(j) * 2.0 - 3.0) - v) * px;
      sad += abs(cur[j * 4 + i] - texture2D(uPrevS, q).r);
    }
    sad += 0.004 * length(v);
    if (sad < best) { best = sad; bv = v; }
  }
  gl_FragColor = vec4(bv / 14.0 + 0.5, clamp(best / 16.0 * 6.0, 0.0, 1.0), 1.0);
}
"""

/* Without motion: the two real frames mixed at the time shown where they agree, the nearest one where they don't
 * (so a moving edge never doubles). */
private const val BLEND_FRAG = """
precision mediump float;
uniform sampler2D uCur;
uniform sampler2D uPrev;
uniform float uT;
uniform float uTravel;
varying vec2 vTexSamplingCoord;
void main() {
  vec4 c = texture2D(uCur, vTexSamplingCoord);
  vec4 p = texture2D(uPrev, vTexSamplingCoord);
  vec3 d3 = abs(c.rgb - p.rgb);
  float d = max(max(d3.r, d3.g), d3.b);
  float agree = 1.0 - smoothstep(0.10, 0.40, d);
  gl_FragColor = mix(uT < 0.5 ? p : c, mix(p, c, uTravel), agree);
}
"""

/* uT = position between the previous (0) and the current (1) real frame; 1 copies the current frame. uTravel is the
 * time shown (uT pulled towards the nearest real frame by the intensity). With motion: the previous frame moved
 * forward by uTravel of the block's shift and the current moved back by the rest, mixed by uTravel; where the match
 * was poor or the two moved samples disagree, the nearest real frame (moved) shows, so nothing doubles. */
private const val FRAGMENT = """
precision highp float;
uniform sampler2D uCur;
uniform sampler2D uPrev;
uniform sampler2D uMotion;
uniform float uT;
uniform float uTravel;
uniform float uHasMotion;
uniform vec2 uReach;
varying vec2 vTexSamplingCoord;
void main() {
  vec2 uv = vTexSamplingCoord;
  if (uT >= 0.999) { gl_FragColor = texture2D(uCur, uv); return; }
  float t = uTravel;
  vec2 v = vec2(0.0); float bad = 1.0;
  if (uHasMotion > 0.5) {
    vec4 m = texture2D(uMotion, uv);
    v = (m.rg - 0.5) * 2.0 * uReach;
    bad = smoothstep(0.30, 0.65, m.b);
  }
  vec4 p = texture2D(uPrev, uv - v * t);
  vec4 c = texture2D(uCur, uv + v * (1.0 - t));
  vec3 d3 = abs(c.rgb - p.rgb);
  float d = max(max(d3.r, d3.g), d3.b);
  float agree = (1.0 - smoothstep(0.10, 0.35, d)) * (1.0 - bad);
  // A poor match says nothing about where the pixel went: the nearest real frame as it is.
  vec4 raw = uT < 0.5 ? texture2D(uPrev, uv) : texture2D(uCur, uv);
  vec4 near = mix(uT < 0.5 ? p : c, raw, bad);
  gl_FragColor = mix(near, mix(p, c, t), agree);
}
"""
