/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * The facts about a playback error that recovery decisions depend on.
 *
 * Foundation M1: moved out of the app (StreamRecovery.kt) unchanged, so [RecoveryRouter] can be shared with the
 * desktop build. The error codes are Media3's `PlaybackException` codes; other engines map their errors onto the
 * same ranges. Reading facts out of a Media3 error stays Android-only (`ErrorFacts.from(PlaybackException)` in the
 * app). The empty companion exists so that extension keeps the old call syntax.
 */
data class ErrorFacts(
    val errorCode: Int,
    val httpStatus: Int? = null,
    val retryAfterSeconds: Long? = null,
    val dnsFailure: Boolean = false,
    val message: String? = null,
) {
    val isNetwork: Boolean get() = errorCode in 2000..2999
    val isTimeout: Boolean get() = errorCode == ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
    val isParsing: Boolean get() = errorCode in 3000..3999
    val isDecoder: Boolean get() = errorCode in 4000..4999
    val isDrm: Boolean get() = errorCode in 6000..6999

    companion object {
        /** Same value as Media3 `PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT` (guarded by ErrorFactsMedia3Test). */
        const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT = 2002
    }
}
