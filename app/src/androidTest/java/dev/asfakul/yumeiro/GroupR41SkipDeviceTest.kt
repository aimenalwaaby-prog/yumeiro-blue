/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.anime.AniSkip
import dev.asfakul.yumeiro.online.anime.AnimeSync
import dev.asfakul.yumeiro.online.anime.SkipMatch
import dev.asfakul.yumeiro.ui.screens.online.SkipButton
import dev.asfakul.yumeiro.ui.screens.video.PlayerHandle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r41 item 54 on a real phone / TV emulator.
 *  a live AniList + AniSkip: "Solo Leveling" numbered straight through (episode 13) is season 2 episode 1
 *    (MAL 58567), the season-2 listing's episode 1 too; "Demon Slayer" episode 27 is the Mugen Train TV arc
 *    episode 1 (MAL 49926). AniSkip answers for the placed episode.
 *  b auto-skip fires even when the player drops the first jump (as while a resume seek or the first buffering is
 *    going on): the real SkipButton over a player whose first seekTo is ignored ends past the intro.
 * Log tag YuR41Skip; "R41_54_RESULT_<x> PASS".
 */
@RunWith(AndroidJUnit4::class)
class GroupR41SkipDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR41Skip", m)
    private var autoWas = true
    private var skipWas = true

    @Before fun setUp() { OnlineSettings.init(ctx); autoWas = OnlineSettings.autoSkip.value; skipWas = OnlineSettings.skipIntro.value }
    @After fun tearDown() { OnlineSettings.setAutoSkip(ctx, autoWas); OnlineSettings.setSkipIntro(ctx, skipWas); AnimeSync.clearOffline("r41-54-b") }

    @Test fun a_liveEntryAndEpisodePlacement() {
        val client = NetworkClient.get(ctx)
        val straight = runCatching { SkipMatch.target(client, "Solo Leveling", 2024, null, null, null, 13) }
        assumeTrue("AniList not reachable: ${straight.exceptionOrNull()}", straight.isSuccess)
        val season2 = SkipMatch.target(client, "Solo Leveling", null, null, null, 2, 1)
        val demon = SkipMatch.target(client, "Demon Slayer: Kimetsu no Yaiba", 2019, null, null, null, 27)
        val movie = SkipMatch.target(client, "Solo Leveling", 2024, null, null, null, 3)
        log("a straight=${straight.getOrNull()} season2=$season2 demon=$demon s1=$movie")
        assertEquals("episode 13 straight through = season 2 episode 1", SkipMatch.Target(58567, 1), straight.getOrNull())
        assertEquals("season 2 listing", SkipMatch.Target(58567, 1), season2)
        assertEquals("Demon Slayer 27 = Mugen Train arc 1", SkipMatch.Target(49926, 1), demon)
        assertEquals("season 1, not the ReAwakening film", SkipMatch.Target(52299, 3), movie)
        val segs = AniSkip.fetch(client, 52299, 3)
        log("a AniSkip 52299/3 -> ${segs?.map { "${it.kind} ${it.startMs}-${it.endMs}" }}")
        assertTrue("AniSkip answers for the placed episode", segs != null)
        log("R41_54_RESULT_A PASS")
    }

    @Test fun b_autoSkipRetriesADroppedJump() {
        OnlineSettings.setSkipIntro(ctx, true); OnlineSettings.setAutoSkip(ctx, true)
        AnimeSync.useOffline("r41-54-b", listOf(AniSkip.Segment(AniSkip.Kind.INTRO, 10_000, 95_000, 1_440_000)))
        val seeks = Collections.synchronizedList(ArrayList<Long>())
        var pos = 20_000L
        val handle = PlayerHandle(positionMs = { pos }, durationMs = { 1_440_000L }, seekTo = { to ->
            seeks += to
            if (seeks.size > 1) pos = to // the first jump is dropped by the player
        })
        compose.mainClock.autoAdvance = false
        compose.setContent { Box(Modifier.fillMaxSize()) { SkipButton(handle) } }
        compose.mainClock.advanceTimeBy(5_000)
        log("b seeks=${seeks.toList()} pos=$pos")
        assertTrue("tried again after the dropped jump (${seeks.toList()})", seeks.size >= 2)
        assertTrue("ends past the intro (pos=$pos)", pos >= 95_000L)
        log("R41_54_RESULT_B PASS")
    }
}
