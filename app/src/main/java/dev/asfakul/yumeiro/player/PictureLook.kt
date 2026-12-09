/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * A4K-3 (owner 2026-11-25, "Anime4K Enhancement v2"): picture presets, the Anime4K filter section and picture controls.
 *
 * Order on the GPU, for every player path (VideoPlayerModal and Shorts):
 *   decoded frame → engine level scale (Presentation) → Anime4K pass × [Tuning.iterations] → [PictureGrade]
 *   (sharpness → white balance → brightness → contrast → black point / lift → gamma → saturation / vibrance → hue →
 *   video filter → grain) → rotation → screen. Subtitles are drawn by the subtitle view above the video surface, so
 *   nothing here touches them. HDR frames pass through untouched (see [PictureGrade]).
 *
 * The grade's values are read by the shader every frame from [live], so a slider move shows on the next frame without
 * rebuilding the effect graph. Only adding or removing a pass (iterations, turning the grade on) rebuilds it.
 */
object PictureLook {
    enum class VideoFilter(val label: String) { NONE("None"), MONO("Black and white"), SEPIA("Sepia"), VINTAGE("Vintage") }

    /** Everything the grade shader needs; neutral = the source picture. */
    data class Grade(
        val brightness: Float = 0f, val contrast: Float = 1f, val saturation: Float = 1f, val gamma: Float = 1f,
        val hue: Float = 0f, val sharpness: Float = 0f, val temperature: Float = 0f, val tint: Float = 0f,
        val lift: Float = 0f, val black: Float = 0f, val vibrance: Float = 0f, val filter: VideoFilter = VideoFilter.NONE,
        val grain: Float = 0f,
    ) {
        val neutral: Boolean get() = this == NEUTRAL
    }

    val NEUTRAL = Grade()

    enum class Look(val label: String, val detail: String, val base: Grade) {
        ORIGINAL("Original", "The source picture, unchanged", NEUTRAL),
        VIVID("Vivid", "Richer colour and a little more contrast", Grade(contrast = 1.08f, saturation = 1.22f, vibrance = 0.3f)),
        WARM(tr(R.string.warm_tone, "Warm Tone"), tr(R.string.warmer_whites_and_skin_tones, "Warmer whites and skin tones"), Grade(temperature = 0.45f, saturation = 1.04f)),
        COOL(tr(R.string.cool_tone, "Cool Tone"), tr(R.string.cooler_crisper_whites, "Cooler, crisper whites"), Grade(temperature = -0.45f, contrast = 1.03f)),
        PASTEL(tr(R.string.soft_pastel, "Soft Pastel"), tr(R.string.softer_contrast_lifted_shadows_gentle_colour, "Softer contrast, lifted shadows, gentle colour"), Grade(brightness = 0.03f, contrast = 0.88f, saturation = 0.82f, lift = 0.05f)),
        CINEMATIC("Cinematic", "Deeper contrast, calmer colour, warm highlights", Grade(contrast = 1.12f, saturation = 0.9f, temperature = 0.12f, tint = -0.05f, black = 0.03f)),
        NIGHT(tr(R.string.night_mode, "Night Mode"), tr(R.string.dimmer_and_warmer_for_dark_rooms, "Dimmer and warmer for dark rooms"), Grade(brightness = -0.08f, contrast = 0.95f, temperature = 0.6f, saturation = 0.95f)),
        GHIBLI(tr(R.string.ghibli_style, "Ghibli Style"), tr(R.string.bright_mid_tones_warm_and_lush, "Bright mid-tones, warm and lush colour"), Grade(contrast = 0.96f, saturation = 1.12f, gamma = 0.94f, temperature = 0.18f, lift = 0.03f, vibrance = 0.2f)),
        NEON(tr(R.string.neon_pop, "Neon Pop"), tr(R.string.bold_colour_and_strong_contrast, "Bold colour and strong contrast"), Grade(contrast = 1.15f, saturation = 1.42f, vibrance = 0.4f, tint = 0.05f)),
        DEEP_BLACK(tr(R.string.deep_black, "Deep Black"), tr(R.string.inky_blacks_best_on_oled_screens, "Inky blacks, best on OLED screens"), Grade(contrast = 1.1f, gamma = 1.05f, black = 0.06f)),
        CUSTOM("Custom", "Your own picture controls", NEUTRAL),
    }

    /** The user's picture controls, applied on top of the preset. Defaults = no change. */
    data class Controls(
        val brightness: Float = 0f, val saturation: Float = 1f, val contrast: Float = 1f, val gamma: Float = 1f,
        val hue: Float = 0f, val sharpness: Float = 0f, val filter: VideoFilter = VideoFilter.NONE,
        /** r41 item 56: Shadows (−1 deepens, +1 opens them up), Vibrance (muted colours only), Warmth (−1 cool, +1 warm). */
        val shadows: Float = 0f, val vibrance: Float = 0f, val warmth: Float = 0f,
    ) {
        fun clamped() = copy(
            brightness = brightness.coerceIn(-0.5f, 0.5f), saturation = saturation.coerceIn(0f, 2f), contrast = contrast.coerceIn(0.5f, 1.5f),
            gamma = gamma.coerceIn(0.5f, 2f), hue = hue.coerceIn(-180f, 180f), sharpness = sharpness.coerceIn(0f, 1f),
            shadows = shadows.coerceIn(-1f, 1f), vibrance = vibrance.coerceIn(-1f, 1f), warmth = warmth.coerceIn(-1f, 1f),
        )
        val neutral: Boolean get() = this == Controls()
    }

    /** Anime4K filter section. Defaults reproduce the V2 pass exactly as it was before (edge gate 0.02, clamp 0.015). */
    data class Tuning(val iterations: Int = 1, val threshold: Float = 0.2f, val range: Float = 0.3f, val grain: Float = 0f) {
        fun clamped() = copy(iterations = iterations.coerceIn(1, MAX_ITERATIONS), threshold = threshold.coerceIn(0f, 1f), range = range.coerceIn(0f, 1f), grain = grain.coerceIn(0f, 1f))
        /** Edge level below which nothing is sharpened. */
        val gateLow: Float get() = 0.1f * threshold
        /** How far past the local min/max a restored pixel may go. */
        val clampMargin: Float get() = 0.05f * range
    }

    const val MAX_ITERATIONS = 3

    /**
     * r41 item 56: Anime4K modes, named after Anime4K's own A / B / C (what each is for, not its CNN shaders, which
     * Media3 cannot run): A restores heavily blurred lines (most streamed anime), B restores gently (cleaner sources,
     * less ringing), C denoises and keeps lines (compressed, blocky sources). Off = no Anime4K pass.
     */
    enum class Mode { OFF, A, B, C }

    /** r41 item 56: shader precision of the Anime4K pass. Half (mediump) is lighter; Full (highp, when the GPU has it) is exact. */
    enum class Precision { FULL, HALF }

    /** r41 item 61: player frame interpolation (Fluid Motion). Off by default: no "soap-opera" look unless picked. */
    enum class Interp(val label: String) { OFF("Off"), AUTO("Auto"), FPS60("60 fps"), FPS120("120 fps") }

    /** r41 item 61: how much of the in-between blend is used. */
    enum class Intensity(val label: String, val strength: Float) { LOW("Low", 0.35f), MEDIUM("Medium", 0.65f), HIGH("High", 1f) }

    data class Profile(
        val look: Look = Look.ORIGINAL, val controls: Controls = Controls(), val tuning: Tuning = Tuning(),
        /** r41 item 56: null = follow the Anime4K switch (profiles saved before modes existed). */
        val mode: Mode? = null,
        val precision: Precision = Precision.HALF,
        val interp: Interp = Interp.OFF,
        val intensity: Intensity = Intensity.MEDIUM,
    ) {
        val isDefault: Boolean get() = this == Profile()
    }

    /** Pure → unit-tested. Preset first, then the user's controls; grain comes from the filter section. */
    fun resolve(p: Profile, heat: HeatGuard.Level = HeatGuard.Level.COOL): Grade {
        val b = p.look.base; val c = p.controls.clamped()
        // r41 item 56: Shadows lifts (positive) or crushes (negative) the dark end; Warmth moves white balance.
        val lift = (b.lift + 0.22f * c.shadows.coerceAtLeast(0f)).coerceIn(0f, 0.4f)
        val black = (b.black + 0.12f * (-c.shadows).coerceAtLeast(0f)).coerceIn(0f, 0.3f)
        // R28-27: the sheet's "Depth" is the sharpness control; it also lifts mid-tone contrast and colour a little
        // so it reads as depth, not only as sharper edges (which a soft or small video barely shows).
        val depth = c.sharpness
        return b.copy(
            brightness = (b.brightness + c.brightness).coerceIn(-0.5f, 0.5f),
            contrast = (b.contrast * c.contrast * (1f + 0.12f * depth)).coerceIn(0.4f, 1.8f),
            saturation = (b.saturation * c.saturation * (1f + 0.10f * depth)).coerceIn(0f, 2.5f),
            gamma = (b.gamma * c.gamma).coerceIn(0.4f, 2.5f),
            hue = wrapHue(b.hue + c.hue),
            // A hot phone keeps its colour but drops the extra samples.
            sharpness = if (heat == HeatGuard.Level.HOT) 0f else maxOf(b.sharpness, c.sharpness),
            filter = if (c.filter != VideoFilter.NONE) c.filter else b.filter,
            grain = p.tuning.clamped().grain,
            lift = lift, black = black,
            vibrance = (b.vibrance + c.vibrance).coerceIn(-1f, 1.5f),
            temperature = (b.temperature + 1.5f * c.warmth).coerceIn(-2f, 2f),
        )
    }

    private fun wrapHue(h: Float): Float { var x = h; while (x > 180f) x -= 360f; while (x < -180f) x += 360f; return x }

    /** r41 item 56: whether Anime4K runs for [p]; profiles without a mode follow the old switch ([legacy]). */
    fun anime4kOn(p: Profile, legacy: Boolean): Boolean = p.mode?.let { it != Mode.OFF } ?: legacy

    /** How many Anime4K passes this device may run now (0 = Anime4K paused). */
    fun allowedIterations(wanted: Int, tier: VideoPrefs.GpuTier, heat: HeatGuard.Level): Int {
        val cap = when (heat) {
            HeatGuard.Level.HOT -> 0
            HeatGuard.Level.WARM -> 1
            HeatGuard.Level.COOL -> when (tier) { VideoPrefs.GpuTier.LOW -> 1; VideoPrefs.GpuTier.MID -> 2; VideoPrefs.GpuTier.HIGH -> MAX_ITERATIONS }
        }
        return wanted.coerceIn(1, MAX_ITERATIONS).coerceAtMost(cap)
    }

    /** What the player shows. A changed control on a named preset reads "Custom (based on …)". */
    fun label(p: Profile): String = when {
        p.look == Look.CUSTOM -> "Custom"
        p.controls.neutral -> p.look.label
        else -> "Custom (based on ${p.look.label})"
    }

    /** Per-title key: online and download titles are "Show · S1E2"; the part before " · " is the show. */
    fun titleKey(title: String): String = title.substringBefore(" · ").trim().lowercase()

    // ── Live values (read by the shaders every frame) ────────────────────────────────────────────────────────────
    class Live(@Volatile var grade: Grade = NEUTRAL, @Volatile var tuning: Tuning = Tuning())
    val live = Live()

    // ── Saved profiles: one global, optional per-title overrides ────────────────────────────────────────────────
    private const val PREFS = "yu_picture"
    private val _global = MutableStateFlow(Profile()); val global: StateFlow<Profile> = _global.asStateFlow()
    private val _overrides = MutableStateFlow<Map<String, Profile>>(emptyMap()); val overrides: StateFlow<Map<String, Profile>> = _overrides.asStateFlow()
    /** The title playing now (key), or null. */
    private val _title = MutableStateFlow<String?>(null); val title: StateFlow<String?> = _title.asStateFlow()
    @Volatile private var loaded = false

    fun init(c: Context) {
        if (loaded) return
        val sp = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _global.value = runCatching { decode(JSONObject(sp.getString("global", "{}")!!)) }.getOrDefault(Profile())
        _overrides.value = runCatching {
            val o = JSONObject(sp.getString("titles", "{}")!!)
            o.keys().asSequence().associateWith { decode(o.getJSONObject(it)) }
        }.getOrDefault(emptyMap())
        loaded = true
    }

    fun setTitle(key: String?) { _title.value = key }

    /** The profile in force for [key] (its override, else the global one). */
    fun profileFor(key: String?): Profile = key?.let { _overrides.value[it] } ?: _global.value
    fun hasOverride(key: String?): Boolean = key != null && key in _overrides.value

    /** Saves [p] globally, or for [key] when [perTitle]. */
    fun save(c: Context, p: Profile, perTitle: Boolean, key: String?) {
        val x = p.copy(controls = p.controls.clamped(), tuning = p.tuning.clamped())
        if (perTitle && key != null) _overrides.value = _overrides.value + (key to x) else _global.value = x
        persist(c)
    }

    /** Stops using a per-title override; the title follows the global profile again. */
    fun clearOverride(c: Context, key: String?) { if (key == null) return; _overrides.value = _overrides.value - key; persist(c) }

    /** Reset all: global profile back to defaults and every per-title override removed. */
    fun resetAll(c: Context) { _global.value = Profile(); _overrides.value = emptyMap(); persist(c) }

    private fun persist(c: Context) {
        val titles = JSONObject().apply { _overrides.value.forEach { (k, v) -> put(k, encode(v)) } }
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("global", encode(_global.value).toString()).putString("titles", titles.toString()).apply()
    }

    internal fun encode(p: Profile) = JSONObject().apply {
        put("look", p.look.name)
        val c = p.controls
        put("b", c.brightness.toDouble()); put("s", c.saturation.toDouble()); put("c", c.contrast.toDouble()); put("g", c.gamma.toDouble())
        put("h", c.hue.toDouble()); put("sh", c.sharpness.toDouble()); put("f", c.filter.name)
        val t = p.tuning
        put("it", t.iterations); put("th", t.threshold.toDouble()); put("ra", t.range.toDouble()); put("gr", t.grain.toDouble())
        put("sd", c.shadows.toDouble()); put("vb", c.vibrance.toDouble()); put("wm", c.warmth.toDouble())
        p.mode?.let { put("mode", it.name) }; put("prec", p.precision.name)
        put("ip", p.interp.name); put("in", p.intensity.name)
    }

    internal fun decode(o: JSONObject): Profile {
        val d = Controls(); val t = Tuning()
        return Profile(
            look = Look.entries.firstOrNull { it.name == o.optString("look") } ?: Look.ORIGINAL,
            controls = Controls(
                o.optDouble("b", d.brightness.toDouble()).toFloat(), o.optDouble("s", d.saturation.toDouble()).toFloat(),
                o.optDouble("c", d.contrast.toDouble()).toFloat(), o.optDouble("g", d.gamma.toDouble()).toFloat(),
                o.optDouble("h", d.hue.toDouble()).toFloat(), o.optDouble("sh", d.sharpness.toDouble()).toFloat(),
                VideoFilter.entries.firstOrNull { it.name == o.optString("f") } ?: VideoFilter.NONE,
                o.optDouble("sd", 0.0).toFloat(), o.optDouble("vb", 0.0).toFloat(), o.optDouble("wm", 0.0).toFloat(),
            ).clamped(),
            tuning = Tuning(o.optInt("it", t.iterations), o.optDouble("th", t.threshold.toDouble()).toFloat(), o.optDouble("ra", t.range.toDouble()).toFloat(), o.optDouble("gr", t.grain.toDouble()).toFloat()).clamped(),
            mode = Mode.entries.firstOrNull { it.name == o.optString("mode") },
            precision = Precision.entries.firstOrNull { it.name == o.optString("prec") } ?: Precision.HALF,
            interp = Interp.entries.firstOrNull { it.name == o.optString("ip") } ?: Interp.OFF,
            intensity = Intensity.entries.firstOrNull { it.name == o.optString("in") } ?: Intensity.MEDIUM,
        )
    }

    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() { loaded = false; _global.value = Profile(); _overrides.value = emptyMap(); _title.value = null; live.grade = NEUTRAL; live.tuning = Tuning() }

    /** Slider text: "+12", "0", "1.20×", "−30°". */
    fun show(v: Float, kind: Kind): String = when (kind) {
        Kind.SIGNED -> (v * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }
        Kind.FACTOR -> "%.2f×".format(v)
        Kind.DEGREES -> "${v.roundToInt()}°"
        Kind.PERCENT -> "${(v * 100).roundToInt()}%"
    }

    enum class Kind { SIGNED, FACTOR, DEGREES, PERCENT }
}
