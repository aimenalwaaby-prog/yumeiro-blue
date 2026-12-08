package dev.asfakul.yumeiro.ui.motion

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.FrameMetrics
import android.view.Window
import dev.asfakul.yumeiro.player.HeatGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * r41 item 61: Yumeiro Fluid Motion Engine, the app side.
 *
 * - Knows the screen: every refresh rate it offers at the current resolution (60 / 90 / 120 / 144 Hz), the rate now,
 *   and whether it can drop low when idle (LTPO / adaptive refresh). It re-reads on display change, rotation and
 *   multi-window ([refresh] from the activity, plus a DisplayListener).
 * - Picks the window's display mode ([decide], pure): Auto leaves it to the system, which on LTPO / adaptive-refresh
 *   screens runs high only while something moves (Compose votes for a high rate during animation and scrolling) and
 *   drops when idle; Highest pins the fastest mode; 60 Hz pins 60. Battery saver, heat, low-RAM devices and Android's
 *   "Remove animations" all cap at 60 Hz (nothing to gain, battery to lose).
 * - While a video is interpolated ([videoTargetHz]) the window asks for at least that rate.
 * - Every Compose animation is already driven by the display's vsync (Choreographer), so it runs at whatever the
 *   screen runs at; there are no fixed-step animation loops in the app (checked r41: no delay(16)-style loops).
 * - Jank detector: FrameMetrics of the window; a frame that takes longer than 1.5 refresh periods counts as janky.
 *
 * Settings are per profile (mt_appearance is profile-scoped, r41 item 57).
 */
object FluidMotion {
    enum class Refresh(val label: String, val detail: String) {
        AUTO("Auto", "High refresh while things move, lower when idle (saves battery on adaptive screens)"),
        MAX("Highest", "Always the fastest rate this screen offers"),
        CAP_60("60 Hz", "Always 60 Hz, lightest on the battery"),
    }

    data class Screen(
        val currentHz: Float = 60f,
        /** Rates offered at the current resolution, ascending. */
        val rates: List<Float> = listOf(60f),
        /** Can the screen drop below 60 when idle (LTPO / adaptive refresh). */
        val adaptive: Boolean = false,
    ) {
        val maxHz: Float get() = rates.maxOrNull() ?: currentHz
        val label: String get() = "${currentHz.roundToInt()} Hz now · up to ${maxHz.roundToInt()} Hz" + if (adaptive) " · adaptive (LTPO)" else ""
    }

    enum class Cap { NONE, BATTERY_OR_HEAT, LOW_END, REDUCED_MOTION }

    data class Decision(
        /** The refresh rate the window asks for; null = the system decides (Auto, adaptive). */
        val hz: Float?,
        val cap: Cap,
    )

    /** Pure: what the window asks for. */
    fun decide(pref: Refresh, screen: Screen, heat: HeatGuard.Level, lowEnd: Boolean, reducedMotion: Boolean, videoHz: Float?): Decision {
        val cap = when {
            heat != HeatGuard.Level.COOL -> Cap.BATTERY_OR_HEAT
            lowEnd -> Cap.LOW_END
            reducedMotion -> Cap.REDUCED_MOTION
            else -> Cap.NONE
        }
        val sixty = nearest(screen.rates, 60f)
        if (pref == Refresh.CAP_60 || cap != Cap.NONE) return Decision(if (screen.maxHz > sixty + 1f) sixty else null, cap)
        if (videoHz != null) return Decision(screen.rates.firstOrNull { it + 0.5f >= videoHz } ?: screen.maxHz, cap)
        return Decision(if (pref == Refresh.MAX) screen.maxHz else null, cap)
    }

    /**
     * Pure (item 61): the output rate for the player's interpolation, or null for none. Auto on 59 Hz+ screens
     * (r46: output sits on the screen's grid, so 24 fps → 60 Hz is even too); battery saver, heat and low-RAM devices
     * turn it off.
     */
    fun videoTarget(interp: dev.asfakul.yumeiro.player.PictureLook.Interp, screen: Screen, heat: HeatGuard.Level, lowEnd: Boolean): Float? {
        if (heat != HeatGuard.Level.COOL || lowEnd) return null
        return when (interp) {
            dev.asfakul.yumeiro.player.PictureLook.Interp.OFF -> null
            // r46: Auto also smooths on 60 Hz screens (24 / 25 / 30 fps to 60); r41 left them untouched, so most phones saw no change.
            dev.asfakul.yumeiro.player.PictureLook.Interp.AUTO -> screen.maxHz.takeIf { it >= 59f }
            dev.asfakul.yumeiro.player.PictureLook.Interp.FPS60 -> minOf(60f, screen.maxHz)
            dev.asfakul.yumeiro.player.PictureLook.Interp.FPS120 -> minOf(120f, screen.maxHz)
        }
    }

    /** Pure: the offered rate closest to [hz]. */
    fun nearest(rates: List<Float>, hz: Float): Float = rates.minByOrNull { abs(it - hz) } ?: hz

    /** Pure: the screen from its modes (refresh rates at [w] x [h]). */
    fun screenOf(currentHz: Float, modes: List<Triple<Int, Int, Float>>, w: Int, h: Int, adaptive: Boolean): Screen {
        val rates = modes.filter { it.first == w && it.second == h }.map { it.third }.ifEmpty { listOf(currentHz) }
            .map { (it * 100).roundToInt() / 100f }.distinct().sorted()
        return Screen(currentHz, rates, adaptive)
    }

    private val _pref = MutableStateFlow(Refresh.AUTO); val pref: StateFlow<Refresh> = _pref.asStateFlow()
    private val _screen = MutableStateFlow(Screen()); val screen: StateFlow<Screen> = _screen.asStateFlow()
    private val _decision = MutableStateFlow(Decision(null, Cap.NONE)); val decision: StateFlow<Decision> = _decision.asStateFlow()
    private val _videoHz = MutableStateFlow<Float?>(null)
    /** The rate an interpolated video wants (null = no interpolation running). */
    val videoTargetHz: StateFlow<Float?> = _videoHz.asStateFlow()

    data class Jank(val frames: Long = 0, val janky: Long = 0, val worstMs: Float = 0f) {
        val percent: Float get() = if (frames == 0L) 0f else janky * 100f / frames
    }
    private val _jank = MutableStateFlow(Jank()); val jank: StateFlow<Jank> = _jank.asStateFlow()

    private var window: Window? = null
    private var listener: DisplayManager.DisplayListener? = null
    private var metrics: Window.OnFrameMetricsAvailableListener? = null
    private var lowEnd = false
    val lowEndDevice: Boolean get() = lowEnd

    fun load(c: Context) {
        val sp = c.getSharedPreferences("mt_appearance", Context.MODE_PRIVATE)
        _pref.value = Refresh.entries.firstOrNull { it.name == sp.getString("fluid_refresh", null) } ?: Refresh.AUTO
    }

    fun setPref(c: Context, r: Refresh) {
        _pref.value = r
        c.getSharedPreferences("mt_appearance", Context.MODE_PRIVATE).edit().putString("fluid_refresh", r.name).apply()
        apply()
    }

    /** The player asks for [hz] while it interpolates (null when it stops). */
    fun setVideoTarget(hz: Float?) { if (_videoHz.value != hz) { _videoHz.value = hz; apply() } }

    fun attach(a: Activity) {
        load(a)
        window = a.window
        lowEnd = runCatching { (a.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice }.getOrDefault(false)
        val dm = a.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        listener?.let { dm.unregisterDisplayListener(it) }
        listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) { refresh(a) }
        }.also { dm.registerDisplayListener(it, Handler(Looper.getMainLooper())) }
        attachJank(a.window)
        refresh(a)
    }

    fun detach(a: Activity) {
        listener?.let { (a.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(it) }
        listener = null
        metrics?.let { runCatching { a.window.removeOnFrameMetricsAvailableListener(it) } }
        metrics = null
        if (window === a.window) window = null
    }

    /** Re-reads the screen (display change, rotation, multi-window) and re-applies the mode. */
    fun refresh(a: Activity) {
        // The screen can be missing (a window not attached yet, a test host); then keep what we had, never crash.
        val d: Display = (if (Build.VERSION.SDK_INT >= 30) runCatching { a.display }.getOrNull() else null)
            ?: runCatching { @Suppress("DEPRECATION") a.windowManager.defaultDisplay }.getOrNull() ?: return
        val mode = d.mode
        val modes = d.supportedModes.map { Triple(it.physicalWidth, it.physicalHeight, it.refreshRate) }
        // Adaptive: Android 15+ adaptive refresh, or a screen that offers rates below 60 at this resolution (LTPO).
        val arr = Build.VERSION.SDK_INT >= 36 && runCatching { d.hasArrSupport() }.getOrDefault(false)
        val ltpo = modes.any { it.first == mode.physicalWidth && it.second == mode.physicalHeight && it.third < 59f }
        _screen.value = screenOf(d.refreshRate, modes, mode.physicalWidth, mode.physicalHeight, arr || ltpo)
        apply()
    }

    private fun reducedMotion(c: Context): Boolean =
        runCatching { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

    private fun apply() {
        val w = window ?: return
        val dec = decide(_pref.value, _screen.value, HeatGuard.level.value, lowEnd, reducedMotion(w.context), _videoHz.value)
        _decision.value = dec
        // A window's context is not always a visual one (it can throw), so try the decor view first and never crash.
        val d: Display = runCatching { w.decorView.display }.getOrNull()
            ?: (if (Build.VERSION.SDK_INT >= 30) runCatching { w.context.display }.getOrNull() else null)
            ?: runCatching { @Suppress("DEPRECATION") w.windowManager.defaultDisplay }.getOrNull() ?: return
        val cur = d.mode
        val id = dec.hz?.let { hz ->
            d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .minByOrNull { abs(it.refreshRate - hz) }?.modeId
        } ?: 0
        val lp = w.attributes
        if (lp.preferredDisplayModeId != id) { lp.preferredDisplayModeId = id; w.attributes = lp }
    }

    /** Heat or battery saver changed: re-apply (called from HeatGuard's observers). */
    fun onHeatChanged() = apply()

    private fun attachJank(w: Window) {
        metrics?.let { runCatching { w.removeOnFrameMetricsAvailableListener(it) } }
        val l = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            val ms = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000f
            val period = 1000f / _screen.value.currentHz.coerceAtLeast(30f)
            frames++; if (ms > period * 1.5f) janky++; if (ms > worst) worst = ms
            // Published twice a second, so showing the numbers does not itself cause a redraw every frame.
            val now = android.os.SystemClock.uptimeMillis()
            if (now - published >= 500) { published = now; _jank.value = Jank(frames, janky, worst) }
        }
        runCatching { w.addOnFrameMetricsAvailableListener(l, Handler(Looper.getMainLooper())) }
        metrics = l
    }

    private var frames = 0L; private var janky = 0L; private var worst = 0f; private var published = 0L

    fun resetJank() { frames = 0; janky = 0; worst = 0f; _jank.value = Jank() }
}
