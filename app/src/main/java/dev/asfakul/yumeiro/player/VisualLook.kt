/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * R28 item 34 (Anime4K Enhancement V2 › Visual presets): Noir, Neon, VHS, CRT, Pixel and Clarity, chosen in the
 * player's Picture & Anime4K sheet next to the V2 presets and applied live through the same effect chain
 * ([PictureChain]): Anime4K restore (when on) → the look → the picture grade. Default is no pass at all.
 *
 * Each look is one GL ES 2 pass compiled for that look only (no branching shader), with a fixed, small number of
 * texture reads per pixel ([Look.taps], 1 to 5). Looks that throw detail away on purpose (Pixel, VHS) and Clarity, which is its own
 * sharpening, replace the Anime4K restore pass instead of stacking a second sharpen on top ([plan]). When the
 * device is hot, the multi-tap looks wait ([HeatGuard]); HDR video and a GPU that refuses the shader play without it
 * (the player's DropGpuEffect step).
 */
object VisualLook {
    enum class Look(val taps: Int) {
        DEFAULT(0), CLARITY(5), NOIR(1), NEON(5), VHS(4), CRT(2), PIXEL(2);

        /** Read on every use, so a language change in the app shows at once. */
        val label: String get() = when (this) {
            DEFAULT -> tr(R.string.look_default, "Default")
            CLARITY -> tr(R.string.look_clarity, "Clarity")
            NOIR -> tr(R.string.look_noir, "Noir")
            NEON -> tr(R.string.look_neon, "Neon")
            VHS -> tr(R.string.look_vhs, "VHS")
            CRT -> tr(R.string.look_crt, "CRT")
            PIXEL -> tr(R.string.look_pixel, "Pixel")
        }
        val detail: String get() = when (this) {
            DEFAULT -> tr(R.string.look_default_detail, "The picture as it is, no look applied")
            CLARITY -> tr(R.string.look_clarity_detail, "Sharper detail and crisper edges without halos")
            NOIR -> tr(R.string.look_noir_detail, "Black and white, deep contrast, a soft vignette")
            NEON -> tr(R.string.look_neon_detail, "Vivid colours with glowing highlights")
            VHS -> tr(R.string.look_vhs_detail, "Tape look: colour bleed, light noise and a drifting tracking line")
            CRT -> tr(R.string.look_crt_detail, "Old TV: scanlines, a phosphor mask and a soft glow")
            PIXEL -> tr(R.string.look_pixel_detail, "Big pixels and fewer colours, like an 8-bit game")
        }
    }

    /** Looks this cheap (texture reads per pixel) still run on a hot device. */
    const val CHEAP_TAPS = 2

    /** Pixel block size in video pixels. */
    const val PIXEL_MIN = 2
    const val PIXEL_MAX = 24
    const val PIXEL_DEFAULT = 6

    /** What the chain runs for a choice: whether the Anime4K restore pass stays, and whether the look pass is added. */
    data class Plan(val restore: Boolean, val look: Boolean)

    /** Pure → unit-tested. Never two sharpening passes, never a costly look on a hot device. */
    fun plan(look: Look, restoreOn: Boolean, heat: HeatGuard.Level): Plan {
        if (look == Look.DEFAULT) return Plan(restoreOn, false)
        val lookAllowed = look.taps <= CHEAP_TAPS || heat != HeatGuard.Level.HOT
        val replacesRestore = look == Look.PIXEL || look == Look.VHS || look == Look.CLARITY
        return Plan(restore = restoreOn && !(lookAllowed && replacesRestore), look = lookAllowed)
    }

    /** "Noir", "Pixel · 6 px"; empty for Default. */
    fun label(look: Look, pixel: Int): String = when (look) {
        Look.DEFAULT -> ""
        Look.PIXEL -> tr(R.string.look_pixel_label, "Pixel · %1\$s px", pixel)
        else -> look.label
    }

    // ── Saved choice (same preferences file as the other V2 choices) ──────────────────────────────────────────────
    private const val PREFS = "yu_video_prefs"
    private val _look = MutableStateFlow(Look.DEFAULT); val look: StateFlow<Look> = _look.asStateFlow()
    private val _pixel = MutableStateFlow(PIXEL_DEFAULT); val pixel: StateFlow<Int> = _pixel.asStateFlow()
    @Volatile private var loaded = false

    fun init(c: Context) {
        if (loaded) return
        val p = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _look.value = Look.entries.firstOrNull { it.name == p.getString("a4k2_look", null) } ?: Look.DEFAULT
        _pixel.value = p.getInt("a4k2_pixel", PIXEL_DEFAULT).coerceIn(PIXEL_MIN, PIXEL_MAX)
        loaded = true
    }

    private fun edit(c: Context, b: android.content.SharedPreferences.Editor.() -> Unit) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(b).apply()

    fun setLook(c: Context, v: Look) { _look.value = v; edit(c) { putString("a4k2_look", v.name) } }
    fun setPixel(c: Context, v: Int) { val x = v.coerceIn(PIXEL_MIN, PIXEL_MAX); _pixel.value = x; edit(c) { putInt("a4k2_pixel", x) } }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() { loaded = false; _look.value = Look.DEFAULT; _pixel.value = PIXEL_DEFAULT }

    @OptIn(UnstableApi::class)
    class Effect(val look: Look, val pixel: Int = PIXEL_DEFAULT) : GlEffect {
        init { require(look != Look.DEFAULT) { "Default has no pass" } }
        override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(look, pixel, useHdr)
    }

    private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = aFramePosition;
  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

    // highp where the GPU has it: scanline rows, noise seeds and 4K pixel indices overflow mediump's precision.
    private const val HEAD = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTexSampler;
uniform vec2 uTexel;
uniform vec2 uSize;
uniform float uTime;
uniform float uPixel;
uniform float uHdr;
varying vec2 vTexSamplingCoord;
float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }
float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
"""

    /** Per look: the body of main(). `p` is the texture coordinate, `c4` the centre sample; write `o` (rgb). */
    internal fun body(look: Look): String = when (look) {
        Look.DEFAULT -> "vec3 o = c4.rgb;"
        // Local contrast: unsharp mask against a 1.5-texel ring, stronger on mid-size detail, clamped to the
        // neighbourhood so edges get crisper without halos; a light midtone curve on top.
        Look.CLARITY -> """
  vec2 t = uTexel * 1.5;
  vec3 c = c4.rgb;
  vec3 a = texture2D(uTexSampler, p + vec2(t.x, t.y)).rgb;
  vec3 b = texture2D(uTexSampler, p + vec2(-t.x, t.y)).rgb;
  vec3 d = texture2D(uTexSampler, p + vec2(t.x, -t.y)).rgb;
  vec3 f = texture2D(uTexSampler, p + vec2(-t.x, -t.y)).rgb;
  vec3 blur = (a + b + d + f) * 0.25;
  vec3 mn = min(min(min(a, b), min(d, f)), c);
  vec3 mx = max(max(max(a, b), max(d, f)), c);
  float detail = abs(luma(c) - luma(blur));
  float amt = 0.9 * smoothstep(0.004, 0.03, detail);
  vec3 o = clamp(c + (c - blur) * amt, mn - 0.02, mx + 0.02);
  o = mix(o, o * o * (3.0 - 2.0 * o), 0.18);
"""
        // Black and white with a film S-curve, slightly crushed blacks, a vignette and very light grain.
        Look.NOIR -> """
  float l = luma(c4.rgb);
  l = smoothstep(0.06, 0.94, l);
  l = pow(l, 1.12);
  vec2 q = p - 0.5;
  l *= 1.0 - 0.55 * dot(q, q);
  l += (hash(p * uSize + uTime) - 0.5) * 0.025;
  vec3 o = vec3(l);
"""
        // Saturation up, contrast up, and a glow from bright neighbours 3 texels away (bloom in one pass).
        Look.NEON -> """
  vec2 t = uTexel * 3.0;
  vec3 c = c4.rgb;
  vec3 g = max(texture2D(uTexSampler, p + vec2(t.x, 0.0)).rgb - 0.55, 0.0)
         + max(texture2D(uTexSampler, p + vec2(-t.x, 0.0)).rgb - 0.55, 0.0)
         + max(texture2D(uTexSampler, p + vec2(0.0, t.y)).rgb - 0.55, 0.0)
         + max(texture2D(uTexSampler, p + vec2(0.0, -t.y)).rgb - 0.55, 0.0);
  float l = luma(c);
  vec3 o = mix(vec3(l), c, 1.65);
  o = (o - 0.5) * 1.12 + 0.5;
  o += g * 0.55 + max(c - 0.6, 0.0) * 0.35;
"""
        // Chroma bleeds sideways (red right, blue left), lines wobble, a tracking band drifts down the frame,
        // colours fade a little and light noise sits on top.
        Look.VHS -> """
  float band = smoothstep(0.0, 0.03, abs(fract(p.y - uTime * 0.07) - 0.5) - 0.44);
  float wob = sin(p.y * 220.0 + uTime * 6.0) * 0.0009 + (1.0 - band) * (hash(vec2(floor(p.y * uSize.y), uTime)) - 0.5) * 0.012;
  vec2 q = vec2(p.x + wob, p.y);
  float sh = uTexel.x * 2.5;
  float r = texture2D(uTexSampler, vec2(q.x + sh, q.y)).r;
  vec3 m = texture2D(uTexSampler, q).rgb;
  float b = texture2D(uTexSampler, vec2(q.x - sh, q.y)).b;
  vec3 o = vec3(r, m.g, b);
  float l = luma(o);
  o = mix(vec3(l), o, 0.82) * vec3(1.03, 0.99, 0.95);
  o += (hash(p * uSize + uTime * 3.1) - 0.5) * 0.07;
  o += (1.0 - band) * 0.06;
"""
        // Slight barrel curve, scanlines every 3 output rows, an RGB phosphor mask per column, glow and vignette.
        Look.CRT -> """
  vec2 q = p * 2.0 - 1.0;
  q *= 1.0 + 0.035 * dot(q, q);
  vec2 uv = q * 0.5 + 0.5;
  if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) { gl_FragColor = vec4(0.0, 0.0, 0.0, c4.a); return; }
  vec3 c = texture2D(uTexSampler, uv).rgb;
  float row = uv.y * uSize.y;
  float scan = 0.72 + 0.28 * (0.5 + 0.5 * cos(row * 2.0944));
  float col = mod(floor(uv.x * uSize.x), 3.0);
  vec3 mask = col < 1.0 ? vec3(1.0, 0.86, 0.86) : (col < 2.0 ? vec3(0.86, 1.0, 0.86) : vec3(0.86, 0.86, 1.0));
  vec3 o = c * scan * mask * 1.18;
  o += max(c - 0.7, 0.0) * 0.25;
  o *= 1.0 - 0.35 * dot(q * 0.5, q * 0.5);
"""
        // Snap to the centre of a uPixel-sized block, then posterise to 8 levels per channel.
        Look.PIXEL -> """
  vec2 block = uTexel * uPixel;
  vec2 uv = (floor(p / block) + 0.5) * block;
  vec3 c = texture2D(uTexSampler, uv).rgb;
  vec3 o = floor(c * 7.0 + 0.5) / 7.0;
"""
    }

    internal fun fragment(look: Look): String = HEAD + """
void main() {
  vec2 p = vTexSamplingCoord;
  vec4 c4 = texture2D(uTexSampler, p);
  if (uHdr > 0.5) { gl_FragColor = c4; return; }
""" + body(look) + """
  gl_FragColor = vec4(clamp(o, 0.0, 1.0), c4.a);
}
"""

    /** Uniforms the look's body reads (the GLSL compiler drops the others, and setting a dropped one throws). */
    internal fun uniformsOf(look: Look): Set<String> =
        listOf("uTexel", "uSize", "uTime", "uPixel").filter { body(look).contains(it) }.toSet() + "uHdr"

    @OptIn(UnstableApi::class)
    private class Program(look: Look, private val pixel: Int, private val hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
        private val used = uniformsOf(look)
        private val gl: GlProgram = try {
            GlProgram(VERTEX, fragment(look)).apply {
                setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            }
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        private var texel = floatArrayOf(0f, 0f)
        private var size = floatArrayOf(1f, 1f)

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            val w = inputWidth.coerceAtLeast(1); val h = inputHeight.coerceAtLeast(1)
            texel = floatArrayOf(1f / w, 1f / h); size = floatArrayOf(w.toFloat(), h.toFloat())
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                gl.use()
                gl.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                if ("uTexel" in used) gl.setFloatsUniform("uTexel", texel)
                if ("uSize" in used) gl.setFloatsUniform("uSize", size)
                // Seconds, wrapped every 10 minutes so float precision holds over a long film.
                if ("uTime" in used) gl.setFloatUniform("uTime", ((presentationTimeUs / 1000L) % 600_000L) / 1000f)
                if ("uPixel" in used) gl.setFloatUniform("uPixel", pixel.toFloat())
                gl.setFloatUniform("uHdr", if (hdr) 1f else 0f)
                gl.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try { gl.delete() } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e) }
        }
    }
}
