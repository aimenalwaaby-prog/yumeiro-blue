/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.profiles.WhosWatchingSettings
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r37 item 8: Settings → Who's Watching? (picker on / off, profiles shown or hidden, locked profiles unlock). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class WhosWatchingSettingsTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performClick(); rule.waitForIdle() }

    // Profiles are kept in memory across test classes: leave no PIN-locked or extra profile for the app-start tests.
    @org.junit.After fun unloadProfiles() { Profiles.resetForTests(ctx) }
    @Before fun reset() { Profiles.resetForTests(ctx) }

    @Test fun pickerAndProfilesFollowTheSettings() {
        assertFalse("one open profile: no picker", Profiles.askAtStart(ctx))
        val kid = Profiles.add(ctx, "Kid", AccentTone.entries.first())
        assertTrue("two profiles: picker by default", Profiles.askPicker(ctx) && Profiles.askAtStart(ctx))
        Profiles.setAskPicker(ctx, false)
        assertFalse("picker off", Profiles.askAtStart(ctx))
        Profiles.setAskPicker(ctx, true)
        assertTrue(Profiles.setEnabled(ctx, kid.id, false))
        assertEquals("hidden profile not offered", listOf(Profiles.DEFAULT), Profiles.offered(ctx).map { it.id })
        assertFalse("only one offered: no picker", Profiles.askAtStart(ctx))
        assertFalse("the open profile can't be hidden", Profiles.setEnabled(ctx, Profiles.DEFAULT, false))
        // Kept across a reload.
        Profiles.unloadForTests()
        assertFalse(Profiles.find(ctx, kid.id)!!.enabled)
    }

    @Test fun lockedProfilesAskToUnlockByDefault() {
        assertTrue("on by default", Profiles.lockPrompt(ctx))
        Profiles.setPin(ctx, Profiles.DEFAULT, "4321")
        Profiles.setAskPicker(ctx, false)
        assertTrue("locked: asks even with the picker off", Profiles.askAtStart(ctx))
        Profiles.setLockPrompt(ctx, false)
        assertFalse(Profiles.askAtStart(ctx))
    }

    @Test fun settingsPageSwitches() {
        assertTrue(SettingsCatalog.Category.WHOS_WATCHING.group == SettingsCatalog.Group.PROFILE)
        val kid = Profiles.add(ctx, "Kid", AccentTone.entries.first())
        rule.setContent { MTPlayerTheme { WhosWatchingSettings(null) } }
        rule.waitForIdle()
        assertTrue(has("ww_ask") && has("ww_lock") && has("ww_show_${kid.id}") && has("ww_show_${Profiles.DEFAULT}"))
        click("ww_ask"); assertFalse(Profiles.askPicker(ctx))
        click("ww_ask"); assertTrue(Profiles.askPicker(ctx))
        click("ww_show_${kid.id}"); assertFalse(Profiles.find(ctx, kid.id)!!.enabled)
        click("ww_show_${Profiles.DEFAULT}"); assertTrue("the open profile stays", Profiles.find(ctx, Profiles.DEFAULT)!!.enabled)
        click("ww_lock"); assertFalse("no lock on the open profile: turns off directly", Profiles.lockPrompt(ctx))
    }
}
