/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.theme.AccentTone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * r36 B11 (#62-11): with a second profile the top bar shows the current profile's avatar; it opens the quick list
 * (every profile + Manage profiles). Picking the open profile just closes the list. Shots r36_quick_<form>_*.png,
 * log tag YuR36Quick (R36_QUICK ...).
 */
@RunWith(AndroidJUnit4::class)
class GroupR36QuickProfileDeviceTest {
    private val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(HangDumpRule()).around(StartupPermissionsRule()).around(rule)
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val form get() = if (ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) "tv" else "phone"
    private var added: String? = null
    private fun log(s: String) = Log.i("YuR36Quick", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun waitFor(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { rule.waitForIdle(); if (ok()) return; Thread.sleep(250) }
        throw AssertionError("timed out: $what")
    }

    @After fun tidy() { added?.let { id -> runCatching { Profiles.remove(ctx, id) } } }

    @Test fun avatarOpensTheQuickList() {
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        log("R36_QUICK before avatar=${has("topbar_profile_action")}")
        val kid = Profiles.add(ctx, "R36 Kid", AccentTone.entries.first()); added = kid.id
        waitFor("the avatar in the top bar") { has("topbar_profile_action") }
        FirstRun.shot("r36_quick_${form}_bar")
        FirstRun.tapVisible(rule, "topbar_profile_action")
        waitFor("the quick list") { has("quick_profile_manage") && has("quick_profile_${kid.id}") && has("quick_profile_${Profiles.DEFAULT}") }
        FirstRun.shot("r36_quick_${form}_list")
        log("R36_QUICK list ok profiles=${Profiles.all(ctx).size}")
        FirstRun.tapVisible(rule, "quick_profile_${Profiles.DEFAULT}")
        waitFor("the list closes") { !has("quick_profile_manage") }
        assertEquals(Profiles.DEFAULT, Profiles.currentId(ctx))
        assertTrue("still on the tabs", has("topbar_profile_action"))
        log("R36_QUICK result ok")
    }
}
