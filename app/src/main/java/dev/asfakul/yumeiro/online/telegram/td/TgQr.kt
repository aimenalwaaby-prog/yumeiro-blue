/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr

/**
 * r31 §11: the QR code for Telegram's "Link desktop device" sign-in. ZXing core (Apache-2.0) only encodes the
 * matrix; Yumeiro draws it. High error correction so the Telegram mark in the middle doesn't stop a scan.
 */
object TgQr {
    /** Only Telegram's own login links are drawn (never an arbitrary string from elsewhere). */
    fun isLoginLink(link: String): Boolean = link.startsWith("tg://login?token=") && link.length > "tg://login?token=".length

    fun matrix(link: String, size: Int): BitMatrix? {
        if (!isLoginLink(link) || size <= 0) return null
        return runCatching {
            QRCodeWriter().encode(
                link, BarcodeFormat.QR_CODE, size, size,
                mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H, EncodeHintType.MARGIN to 1),
            )
        }.getOrNull()
    }

    fun bitmap(link: String, size: Int): Bitmap? {
        val m = matrix(link, size) ?: return null
        val w = m.width; val h = m.height
        val px = IntArray(w * h)
        for (y in 0 until h) { val row = y * w; for (x in 0 until w) px[row + x] = if (m[x, y]) DARK else Color.WHITE }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private const val DARK = 0xFF101418.toInt()

    fun steps(): List<String> = listOf(
        tr(R.string.tg_qr_step_open, "Open Telegram on your phone"),
        tr(R.string.tg_qr_step_devices, "Go to Settings, then Devices"),
        tr(R.string.tg_qr_step_link, "Tap Link Desktop Device and point the camera at this code"),
    )
}
