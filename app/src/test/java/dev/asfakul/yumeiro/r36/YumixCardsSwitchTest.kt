/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.online.YumixDeck
import dev.asfakul.yumeiro.ui.screens.online.YumixDeckPrefs
import dev.asfakul.yumeiro.ui.screens.settings.YumixCardsSettingsSection
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 Form 1 (#74 comment): "switch off Yumix Genres / Services / Discover cards". Each card of the Yumix hand has
 * its own switch in Settings › Layout; a card switched off leaves the hand, the choice stays after a restart and
 * belongs to the profile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class YumixCardsSwitchTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun clean() {
        YumixDeck.Card.entries.forEach { YumixDeckPrefs.setOn(ctx, it, true) }
    }

    @Test fun switchedOffCardsLeaveTheHand() {
        val all = YumixDeck.cards(discover = true, upcoming = true, lastWatched = true, forYou = true)
        assertEquals(YumixDeck.Card.entries, all)
        val off = setOf(YumixDeck.Card.GENRES, YumixDeck.Card.SERVICES, YumixDeck.Card.DISCOVER)
        val left = YumixDeck.cards(discover = true, upcoming = true, lastWatched = true, forYou = true, hidden = off)
        assertEquals(listOf(YumixDeck.Card.COMING_UP, YumixDeck.Card.LAST_WATCHED, YumixDeck.Card.IF_YOU_LIKE, YumixDeck.Card.RANDOM_FOR_YOU), left)
        // Fewer than three left: no hand at all (as before).
        val few = YumixDeck.cards(discover = true, upcoming = true, lastWatched = true, forYou = true, hidden = YumixDeck.Card.entries.toSet() - YumixDeck.Card.GENRES - YumixDeck.Card.DISCOVER)
        assertTrue(few.isEmpty())
    }

    @Test fun settingsSwitchesAreKept() {
        rule.setContent { MTPlayerTheme { Column(Modifier.verticalScroll(rememberScrollState())) { YumixCardsSettingsSection() } } }
        for (c in listOf(YumixDeck.Card.GENRES, YumixDeck.Card.SERVICES, YumixDeck.Card.DISCOVER)) {
            rule.onNodeWithTag("yumix_card_switch_${c.tag}", true).performScrollTo().performClick()
            rule.waitForIdle()
        }
        val off = setOf(YumixDeck.Card.GENRES, YumixDeck.Card.SERVICES, YumixDeck.Card.DISCOVER)
        assertEquals(off, YumixDeckPrefs.hidden.value)
        // A restart reads the same choice back.
        YumixDeckPrefs.init(ctx)
        assertEquals(off, YumixDeckPrefs.hidden.value)
        assertTrue("kept per profile", "yumix_deck" in Profiles.SCOPED_PREFS)
        // On again.
        rule.onNodeWithTag("yumix_card_switch_genres", true).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(off - YumixDeck.Card.GENRES, YumixDeckPrefs.hidden.value)
    }
}
