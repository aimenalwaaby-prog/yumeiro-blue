/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import android.content.Context

/**
 * r39 item 32: how much of an episode must be watched before trackers hear about it (Settings → Tracking).
 * 85 % by default, as before; 50–100 %. Intros, recaps and a quick skip to the end never reach it by accident.
 */
object TrackThreshold {
    const val DEFAULT = 85
    const val MIN = 50
    const val MAX = 100
    @Volatile private var percent = DEFAULT

    fun init(context: Context) {
        percent = context.applicationContext.getSharedPreferences("tracking_v2", Context.MODE_PRIVATE).getInt("threshold", DEFAULT).coerceIn(MIN, MAX)
    }

    fun percent(): Int = percent
    fun fraction(): Double = percent / 100.0

    fun set(context: Context, value: Int) {
        percent = value.coerceIn(MIN, MAX)
        context.applicationContext.getSharedPreferences("tracking_v2", Context.MODE_PRIVATE).edit().putInt("threshold", percent).apply()
    }

    /** True when [positionMs] of [durationMs] counts as watched. */
    fun reached(positionMs: Long, durationMs: Long, p: Int = percent): Boolean = durationMs > 0 && positionMs >= durationMs * (p.coerceIn(MIN, MAX) / 100.0)
}
