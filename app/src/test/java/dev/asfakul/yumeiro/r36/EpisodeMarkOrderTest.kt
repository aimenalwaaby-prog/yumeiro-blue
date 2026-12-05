/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.ui.screens.online.EpisodeOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 B1 (#62-1): hold an episode to mark it watched (or not watched), also every episode up to it.
 * r36 B2 (#62-2): episodes can be ordered newest first, so the latest of a long series is on top.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpisodeMarkOrderTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() { Privacy.setIncognito(ctx, false); OnlineHistory.resetForTests(); OnlineHistory.seedForTests(ctx, emptyList()) }
    @After fun tidy() { OnlineHistory.clear(ctx) }

    @Test fun markingWatchedShowsAsWatchedAndUndoes() {
        OnlineHistory.markWatched(ctx, "Demo", listOf("ep1", "ep2"), true)
        assertTrue(OnlineHistory.progressOf("Demo", "ep1")?.finished == true)
        assertTrue(OnlineHistory.progressOf("Demo", "ep2")?.finished == true)
        OnlineHistory.markWatched(ctx, "Demo", listOf("ep2"), false)
        assertNull(OnlineHistory.progressOf("Demo", "ep2"))
        assertTrue(OnlineHistory.progressOf("Demo", "ep1")?.finished == true)
    }

    @Test fun marksSurviveARestart() {
        OnlineHistory.markWatched(ctx, "Demo", listOf("ep7"), true)
        OnlineHistory.flush(); OnlineHistory.resetForTests(); OnlineHistory.ensureLoaded(ctx)
        assertTrue(OnlineHistory.progressOf("Demo", "ep7")?.finished == true)
    }

    @Test fun incognitoMarksNothing() {
        Privacy.setIncognito(ctx, true)
        OnlineHistory.markWatched(ctx, "Demo", listOf("ep3"), true)
        Privacy.setIncognito(ctx, false)
        assertFalse(OnlineHistory.progressOf("Demo", "ep3")?.finished == true)
    }

    private val eps = listOf("E1", "E2", "E3", "E4").withIndex().toList()

    @Test fun newestFirstReversesAndKeepsPlayIndexes() {
        assertEquals(listOf(3, 2, 1, 0), EpisodeOrder.arrange(eps, newestFirst = true).map { it.index })
        assertEquals(listOf(0, 1, 2, 3), EpisodeOrder.arrange(eps, newestFirst = false).map { it.index })
        assertEquals(1, EpisodeOrder.placeOf(EpisodeOrder.arrange(eps, true), 2))
    }

    @Test fun upToHereCoversTheEarlierEpisodes() {
        assertEquals(listOf("E1", "E2", "E3"), EpisodeOrder.upTo(eps, 2).map { it.value })
        assertEquals(listOf("E1", "E2", "E3"), EpisodeOrder.upTo(EpisodeOrder.arrange(eps, true), 2).map { it.value })
    }
}
