/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui

import android.Manifest
import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.MainActivity
import dev.asfakul.yumeiro.network.Connectivity
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * r31 §6: one Music page. Online it opens on the Mix, offline it shows the device audio, and the Mix comes back
 * with the connection. G6-MO1 kept: a view the user opened (Online music) returns after a drop.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MusicModeReconnectTest {
    val rule = createAndroidComposeRule<MainActivity>()
    private val grantRule = object : org.junit.rules.ExternalResource() {
        override fun before() {
            Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
            shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(
                Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO,
            )
        }
    }
    @get:Rule val chain: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(grantRule).around(rule)

    @After fun online() = Connectivity.overrideForTests(true)

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 700) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun waitFor(tag: String, ms: Long = 8_000) = rule.waitUntil(ms) { rule.mainClock.advanceTimeBy(100); exists(tag) }

    /** The Music page title ("Music", "On device", "Online"). */
    private fun modeTitle(): String = rule.onNodeWithTag("music_title", useUnmergedTree = false).fetchSemanticsNode().let { n ->
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
    }

    @Test fun oneMusicPageFollowsTheConnection() {
        dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.resetForTests()
        dev.asfakul.yumeiro.ui.screens.extras.ExploreTour.resetForTests()
        Connectivity.overrideForTests(true)
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitUntil(10_000) { exists("nav_tab_music") }
        settle(1_000)
        rule.onNodeWithTag("nav_tab_music", true).performClick(); settle(1_000)
        waitFor("music_title")
        waitFor("music_mix")
        assertTrue("no source menu on the title", !exists("music_source_switch"))
        assertTrue("online the page is the Mix: [${modeTitle()}]", modeTitle() == "Music")

        Connectivity.overrideForTests(false); settle(1_000)
        waitFor("music_screen_root")
        assertTrue("offline shows the device audio: [${modeTitle()}]", "On device" in modeTitle())

        Connectivity.overrideForTests(true); settle(1_000)
        waitFor("music_mix")
        assertTrue("the Mix comes back: [${modeTitle()}]", modeTitle() == "Music")

        // G6-MO1: the user opens Online music from the Mix; it returns after a drop.
        rule.onNodeWithTag("music_mix_online", true).performClick(); settle()
        assertTrue("Online not opened: [${modeTitle()}]", "Online" in modeTitle())
        Connectivity.overrideForTests(false); settle(1_000)
        assertTrue("offline must leave Online: [${modeTitle()}]", "On device" in modeTitle())
        Connectivity.overrideForTests(true); settle(1_000)
        assertTrue("the opened Online must return: [${modeTitle()}]", "Online" in modeTitle())
        // Back returns to the Mix.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle(1_000)
        waitFor("music_mix")
        assertTrue("Back returns to the Mix: [${modeTitle()}]", modeTitle() == "Music")
    }
}
