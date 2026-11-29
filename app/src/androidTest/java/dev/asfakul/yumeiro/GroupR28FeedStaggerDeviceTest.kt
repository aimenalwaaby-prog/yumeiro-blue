/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.components.Entrance
import dev.asfakul.yumeiro.ui.components.LocalReducedMotion
import dev.asfakul.yumeiro.ui.screens.online.PosterCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 49 (owner: "add stagger, like both-sides stagger: left in from left, right in from right, middle rises").
 * Three real feed cards ([PosterCard], the card of Home's rows and the Yumix grid) in one row, with motion on. The test
 * clock is held, so the first frames are read mid-entrance and compared with where the cards come to rest:
 * the left card starts to the left of its place, the right one to the right, the middle one below its place and not
 * sideways. Fail-before: the old entrance only rose (every card dx = 0). Log tag YuR28Stagger.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28FeedStaggerDeviceTest {
    @get:Rule val compose = createComposeRule()
    private fun log(s: String) = Log.i("YuR28Stagger", s)
    private val names = listOf("YuStag Left", "YuStag Middle", "YuStag Right")

    private fun at(name: String): Offset = compose.onAllNodesWithText(name, substring = false, useUnmergedTree = true)
        .fetchSemanticsNodes().first().positionInRoot

    @Test fun bothSidesStagger() {
        Entrance.resetForTest()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MTPlayerTheme {
                CompositionLocalProvider(LocalReducedMotion provides false) {
                    Row(Modifier.fillMaxWidth()) {
                        names.forEachIndexed { i, n ->
                            Box(Modifier.weight(1f)) {
                                PosterCard(OnlineItem(name = n, url = "https://stagger.invalid/$i", api = "YuStag", posterUrl = null),
                                    onClick = {}, modifier = Modifier.fillMaxWidth(), actions = false)
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame()
        val start = names.map { at(it) }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        val rest = names.map { at(it) }
        val d = start.zip(rest) { a, b -> a - b }
        log("GR28_STAGGER start=$start rest=$rest d=$d")
        val left = d[0].x < -8f
        val right = d[2].x > 8f
        val middleRises = d[1].y > 4f && kotlin.math.abs(d[1].x) < 2f
        log("GR28_STAGGER left_from_left ${if (left) "PASS" else "FAIL"} dx=${d[0].x}")
        log("GR28_STAGGER right_from_right ${if (right) "PASS" else "FAIL"} dx=${d[2].x}")
        log("GR28_STAGGER middle_rises ${if (middleRises) "PASS" else "FAIL"} d=${d[1]}")
        // Once in, nothing keeps moving (draw-only layer; the second read equals the resting place).
        compose.mainClock.advanceTimeBy(1_000)
        val still = names.map { at(it) } == rest
        log("GR28_STAGGER settles ${if (still) "PASS" else "FAIL"}")
        log("GR28_STAGGER_RESULT ${if (left && right && middleRises && still) "PASS" else "FAIL"}")
        assertTrue("left card comes from the left: ${d[0]}", left)
        assertTrue("right card comes from the right: ${d[2]}", right)
        assertTrue("middle card rises: ${d[1]}", middleRises)
        assertTrue("cards settle", still)
    }
}
