/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * r34 item 21: logos from the web (channels, extensions, teams, studios, sites) are often a white or a black
 * mark on a transparent background, which vanishes on a light (or dark) theme. Each logo is measured once
 * (a 24×24 sample: how much of it is see-through and how bright the visible part is) and, only when it would
 * blend into the surface under it, gets a soft contrasting backdrop. Opaque images and logos that already
 * stand out are left exactly as they are.
 */
object LogoContrast {
    enum class Backdrop { NONE, DARK, LIGHT }

    /** [clear]: share of pixels that are (mostly) transparent, 0..1. [light]: alpha-weighted brightness of the rest, 0..1. */
    data class Sample(val clear: Float, val light: Float)

    private val samples = ConcurrentHashMap<String, Sample>()
    private const val MAX = 600

    /** Pure: what the logo needs on a surface of brightness [surface] (0 black .. 1 white). */
    fun decide(s: Sample, surface: Float): Backdrop {
        if (s.clear < 0.12f) return Backdrop.NONE // an opaque tile brings its own background
        if (kotlin.math.abs(s.light - surface) >= 0.42f) return Backdrop.NONE
        return if (surface > 0.5f) Backdrop.DARK else Backdrop.LIGHT
    }

    /** Pure: measures ARGB [pixels]. */
    fun measure(pixels: IntArray): Sample {
        if (pixels.isEmpty()) return Sample(0f, 0.5f)
        var clear = 0; var weight = 0.0; var sum = 0.0
        for (c in pixels) {
            val a = (c ushr 24) and 0xFF
            if (a < 40) { clear++; continue }
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            val l = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
            val w = a / 255.0
            sum += l * w; weight += w
        }
        return Sample(clear.toFloat() / pixels.size, if (weight > 0) (sum / weight).toFloat() else 0.5f)
    }

    fun cached(key: String): Sample? = samples[key]

    internal fun sample(key: String, d: Drawable): Sample? {
        samples[key]?.let { return it }
        val src = (d as? BitmapDrawable)?.bitmap ?: return null
        val bmp = runCatching {
            val soft = if (android.os.Build.VERSION.SDK_INT >= 26 && src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
            Bitmap.createScaledBitmap(soft, 24, 24, true)
        }.getOrNull() ?: return null
        val px = IntArray(24 * 24)
        bmp.getPixels(px, 0, 24, 0, 0, 24, 24)
        if (bmp !== src) bmp.recycle()
        val s = measure(px)
        if (samples.size > MAX) samples.clear()
        samples[key] = s
        return s
    }
}

/**
 * A web logo that stays visible on every theme (see [LogoContrast]). [surface] is the colour right under it
 * (defaults to the page surface). The backdrop fades in, so lists never flash.
 */
@Composable
fun AdaptiveLogo(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    shape: Shape = yuRound(6),
    inset: Dp = 2.dp,
    surface: Color = Color.Unspecified,
    onSuccess: () -> Unit = {},
) {
    val p = LocalMtPalette.current
    val under = if (surface == Color.Unspecified) p.surface else surface
    val key = model.orEmpty()
    var sample by remember(key) { mutableStateOf(LogoContrast.cached(key)) }
    var loaded by remember(key) { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(loaded) {
        val d = loaded ?: return@LaunchedEffect
        if (sample == null) sample = withContext(Dispatchers.Default) { LogoContrast.sample(key, d) }
    }
    val need = sample?.let { LogoContrast.decide(it, under.luminance()) } ?: LogoContrast.Backdrop.NONE
    val target = when (need) {
        LogoContrast.Backdrop.DARK -> Color(0xFF17151C).copy(alpha = 0.82f)
        LogoContrast.Backdrop.LIGHT -> Color.White.copy(alpha = 0.88f)
        LogoContrast.Backdrop.NONE -> Color.Transparent
    }
    val back by animateColorAsState(target, tween(220), label = "logoBackdrop")
    val pad by androidx.compose.animation.core.animateDpAsState(if (need == LogoContrast.Backdrop.NONE) 0.dp else inset, tween(220), label = "logoInset")
    val context = LocalContext.current
    // Software bitmaps only for logos (tiny), so the sample can read pixels; Coil still caches them.
    val request = remember(key) { ImageRequest.Builder(context).data(model).allowHardware(false).crossfade(true).build() }
    Box(modifier.background(back, shape), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = request, contentDescription = contentDescription, contentScale = contentScale,
            onSuccess = { st -> loaded = st.result.drawable; onSuccess() },
            modifier = Modifier.fillMaxSize().padding(pad),
        )
    }
}
