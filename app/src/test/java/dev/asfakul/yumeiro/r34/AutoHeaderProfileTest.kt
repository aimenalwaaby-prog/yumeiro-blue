/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import androidx.media3.common.PlaybackException
import dev.asfakul.yumeiro.online.AccessLadder
import dev.asfakul.yumeiro.player.ErrorFacts
import dev.asfakul.yumeiro.player.RecoveryRouter
import dev.asfakul.yumeiro.player.RecoveryRouter.Step
import dev.asfakul.yumeiro.stream.MediaKind
import dev.asfakul.yumeiro.stream.StreamResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r34 item 30: "some videos only play after switching Auto to Browser / VLC / Media player by hand".
 * Auto tried those header profiles only for 401/403-style refusals; hosts that refuse with 404, 400, 5xx or answer
 * with an HTML page never got them.
 */
class AutoHeaderProfileTest {
    private val http = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    private val parse = PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
    private fun plain(code: Int, status: Int? = null) = RecoveryRouter.Input(
        ErrorFacts(code, status), false, true, true, false, 0, false, 0, AccessLadder.ACCESS_CODES,
        hintCodes = AccessLadder.HINT_CODES,
    )

    @Test fun playerTriesProfilesForDisguisedRefusals() {
        for (s in listOf(404, 400, 406, 418, 500, 502, 503)) {
            assertEquals("HTTP $s", Step.HeaderVariant("vlc"), RecoveryRouter.route(plain(http, s)) { "vlc" })
        }
        assertEquals("HTML page instead of the playlist", Step.HeaderVariant("vlc"), RecoveryRouter.route(plain(parse)) { "vlc" })
        // Every profile tried: the usual recovery takes over.
        assertEquals(Step.Generic, RecoveryRouter.route(plain(http, 404)) { null })
    }

    @Test fun onlineSourcesStillFailOverAndOtherErrorsAreUntouched() {
        val online = RecoveryRouter.Input(ErrorFacts(http, 404), false, true, true, false, 0, true, 1, AccessLadder.ACCESS_CODES, hintCodes = AccessLadder.HINT_CODES)
        assertEquals(Step.NextSource(refused = false), RecoveryRouter.route(online) { "x" })
        var asked = false
        assertEquals(Step.Generic, RecoveryRouter.route(plain(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)) { asked = true; "x" })
        assertFalse(asked)
    }

    @Test fun resolverProbeWidensTheSameWay() {
        assertTrue(StreamResolver.headerRetryWorth(true, 403, MediaKind.UNKNOWN, MediaKind.HLS))
        assertTrue(StreamResolver.headerRetryWorth(true, 404, MediaKind.UNKNOWN, MediaKind.HLS))
        assertTrue(StreamResolver.headerRetryWorth(true, 502, MediaKind.UNKNOWN, null))
        assertTrue("web page for a .m3u8 link", StreamResolver.headerRetryWorth(true, 200, MediaKind.WEB_PAGE, MediaKind.HLS))
        assertFalse("a real page link", StreamResolver.headerRetryWorth(true, 200, MediaKind.WEB_PAGE, null))
        assertFalse("region lock", StreamResolver.headerRetryWorth(true, 451, MediaKind.UNKNOWN, MediaKind.HLS))
        assertFalse("no answer", StreamResolver.headerRetryWorth(false, 0, MediaKind.UNKNOWN, MediaKind.HLS))
        assertFalse(StreamResolver.headerRetryWorth(true, 200, MediaKind.HLS, MediaKind.HLS))
    }

    @Test fun profilesOnlyForWebLinks() {
        assertTrue(AccessLadder.appliesTo("https://cdn.example.com/live.m3u8"))
        assertFalse(AccessLadder.appliesTo("http://127.0.0.1:8123/tg/5"))
        assertFalse(AccessLadder.appliesTo("http://localhost/x"))
        assertFalse(AccessLadder.appliesTo("http://[::1]:9000/x"))
        assertFalse(AccessLadder.appliesTo("content://media/1"))
    }
}
