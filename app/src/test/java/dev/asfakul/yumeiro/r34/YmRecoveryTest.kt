/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.youtube.music.YmRecovery
import dev.asfakul.yumeiro.youtube.music.YmRecovery.Reason
import dev.asfakul.yumeiro.youtube.music.YmRecovery.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r34 item 10: a YouTube Music song that fails to load is reloaded once, then skipped; the stop says why. */
class YmRecoveryTest {
    @Test fun reloadOnceThenSkipThenStop() {
        assertEquals(Step.REFRESH, YmRecovery.decide(youTube = true, failures = 0, hasNext = true))
        assertEquals(Step.SKIP, YmRecovery.decide(youTube = true, failures = 1, hasNext = true))
        assertEquals(Step.STOP, YmRecovery.decide(youTube = true, failures = 1, hasNext = false))
        assertEquals(Step.STOP, YmRecovery.decide(youTube = false, failures = 0, hasNext = true))
    }

    @Test fun reasonsPeopleCanActOn() {
        assertEquals(Reason.BOT_WALL, YmRecovery.reasonOf("Sign in to confirm you're not a bot", 2001))
        assertEquals(Reason.UNAVAILABLE, YmRecovery.reasonOf("This video is unavailable", 2001))
        assertEquals(Reason.AGE, YmRecovery.reasonOf("Sign in to confirm your age. This video may be inappropriate", 2001))
        assertEquals(Reason.NETWORK, YmRecovery.reasonOf("timeout", 2002))
        assertEquals(Reason.OTHER, YmRecovery.reasonOf(null, 4001))
    }

    @Test fun extractionFailuresReachThePlayerAsNetworkErrorsAndRecoveryIsOnTheProcessPlayer() {
        val ds = File("src/main/java/dev/asfakul/yumeiro/youtube/YouTubeAudioDataSource.kt").readText()
        assertTrue("extraction errors are not raised as network errors", "HttpDataSourceException(" in ds && "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED" in ds)
        val svc = File("src/main/java/dev/asfakul/yumeiro/service/PlaybackService.kt").readText()
        assertTrue("recovery not attached to the process player", "YmRecovery.attach(" in svc)
    }
}
