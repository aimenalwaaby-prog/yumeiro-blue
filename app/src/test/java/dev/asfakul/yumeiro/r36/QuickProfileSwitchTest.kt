/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.components.MTTopBar
import dev.asfakul.yumeiro.ui.screens.profiles.ProfileTopButton
import dev.asfakul.yumeiro.ui.screens.profiles.QuickProfileSheet
import dev.asfakul.yumeiro.ui.screens.profiles.QuickProfiles
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r36 B11 (#62-11): quick profile switch from the top bar (CloudStream's home avatar, behaviour only). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuickProfileSwitchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = rule.activity

    @Before fun clean() { Profiles.resetForTests(ctx) }
    @After fun done() { Profiles.resetForTests(ctx) }

    @Test fun offeredOnlyWithSeveralProfiles() {
        assertFalse(QuickProfiles.offered(ctx, Profiles.all(ctx).size))
        Profiles.add(ctx, "Kid", AccentTone.entries.first())
        assertTrue(QuickProfiles.offered(ctx, Profiles.all(ctx).size))
    }

    @Test fun theAvatarSitsInTheTopBarAndOpensTheList() {
        val me = Profiles.all(ctx).first()
        var opened = 0
        rule.setContent { MTPlayerTheme { MTTopBar(title = "Yumix", searchQuery = "", onSearchQueryChange = {}, onInboxClick = {},
            profileButton = { ProfileTopButton(me, onClick = { opened++ }) }) } }
        rule.onAllNodesWithTag("topbar_profile_action").assertCountEquals(1)
        rule.onNodeWithTag("topbar_profile_action").performClick()
        assertEquals(1, opened)
    }

    @Test fun theListShowsEveryProfileAndManage() {
        val kid = Profiles.add(ctx, "Kid", AccentTone.entries.first())
        val adult = Profiles.add(ctx, "Adult", AccentTone.entries.last())
        assertTrue(Profiles.setPin(ctx, adult.id, "4321"))
        var manage = 0; var closed = 0
        rule.setContent { MTPlayerTheme { QuickProfileSheet(rule.activity, open = true, onDismiss = { closed++ }, onManage = { manage++ }) } }
        rule.waitForIdle()
        listOf(Profiles.DEFAULT, kid.id, adult.id).forEach { rule.onAllNodesWithTag("quick_profile_$it", true).assertCountEquals(1) }
        // The open profile: the list just closes, nothing restarts.
        rule.onNodeWithTag("quick_profile_${Profiles.DEFAULT}", true).performClick()
        rule.waitForIdle()
        assertEquals(Profiles.DEFAULT, Profiles.currentId(ctx))
        assertEquals(1, closed)
        // A locked profile asks for its PIN first and does not switch on its own.
        rule.onNodeWithTag("quick_profile_${adult.id}", true).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("pin_pad", true).assertCountEquals(1)
        assertEquals(Profiles.DEFAULT, Profiles.currentId(ctx))
    }

    @Test fun manageOpensProfiles() {
        Profiles.add(ctx, "Kid", AccentTone.entries.first())
        var manage = 0
        rule.setContent { MTPlayerTheme { QuickProfileSheet(rule.activity, open = true, onDismiss = {}, onManage = { manage++ }) } }
        rule.waitForIdle()
        rule.onNodeWithTag("quick_profile_manage", true).performClick()
        assertEquals(1, manage)
    }
}
