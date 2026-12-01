/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Foundation M1 guardrail: the shared [ErrorFacts] still agrees with Media3's error codes.
 * (`ErrorFacts.from(PlaybackException)` is not tested here: a PlaybackException needs Android's SystemClock, which a
 * plain JVM unit test does not have; its body was moved unchanged.)
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ErrorFactsMedia3Test {
    @Test fun timeoutCodeMatchesMedia3() {
        assertEquals(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, ErrorFacts.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        assertTrue(ErrorFacts(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT).isTimeout)
    }

    @Test fun rangesMatchMedia3Families() {
        assertTrue(ErrorFacts(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED).isNetwork)
        assertTrue(ErrorFacts(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED).isParsing)
        assertTrue(ErrorFacts(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED).isDecoder)
        assertTrue(ErrorFacts(PlaybackException.ERROR_CODE_DRM_UNSPECIFIED).isDrm)
        assertFalse(ErrorFacts(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED).isNetwork)
    }
}
