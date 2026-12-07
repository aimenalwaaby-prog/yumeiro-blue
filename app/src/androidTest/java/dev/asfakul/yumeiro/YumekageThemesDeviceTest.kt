/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.ui.screens.settings.AppearanceSettingsCard
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import dev.asfakul.yumeiro.ui.theme.Yumekage
import dev.asfakul.yumeiro.ui.tv.LocalTvMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r37 item 1: Settings > Appearance lists the 19 Yumekage themes under their own heading; tapping one saves it and the
 * screen is drawn in that theme's palette (background + accent read from LocalMtPalette inside MTPlayerTheme).
 * Old code: no theme_yumekage_head / theme_<name> rows. Log tag YuR37Theme.
 */
@RunWith(AndroidJUnit4::class)
class YumekageThemesDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private var modeBefore = ThemeMode.SYSTEM
    private var accentBefore = AccentTone.GOLD
    @Volatile private var bg: Color = Color.Unspecified
    @Volatile private var accent: Color = Color.Unspecified

    @Before fun setUp() {
        ThemeSettings.init(ctx); modeBefore = ThemeSettings.mode.value; accentBefore = ThemeSettings.accent.value
        ThemeSettings.setAccent(ctx, AccentTone.GOLD); ThemeSettings.setAmoled(ctx, false)
    }

    @After fun tearDown() { ThemeSettings.setMode(ctx, modeBefore); ThemeSettings.setAccent(ctx, accentBefore) }

    @Test fun everyYumekageThemeIsPickedAndDrawn() {
        val amoled = ThemeSettings.amoled.value
        compose.setContent {
            CompositionLocalProvider(LocalTvMode provides Edition.isTv) {
                MTPlayerTheme {
                    val p = LocalMtPalette.current
                    SideEffect { bg = p.background; accent = p.accent }
                    FirstRun.AppBackground { Column(Modifier.verticalScroll(rememberScrollState())) { AppearanceSettingsCard() } }
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("theme_yumekage_head", true).fetchSemanticsNodes().isNotEmpty() }
        val set = ThemeMode.entries.filter { it.yumekage }
        assertEquals(19, set.size)
        val bad = mutableListOf<String>()
        set.forEach { m ->
            val want = Yumekage.of(m)!!
            compose.onNodeWithTag("theme_${m.name.lowercase()}", true).performScrollTo().performClick()
            val ok = runCatching { compose.waitUntil(5_000) { accent == want.accent && bg == want.background }; true }.getOrDefault(false)
            Log.i("YuR37Theme", "R37_THEME ${m.label} saved=${ThemeSettings.mode.value} ok=$ok bg=$bg accent=$accent")
            if (ThemeSettings.mode.value != m || !ok) bad += m.label
            if (m == ThemeMode.YUMEKAGE || m == ThemeMode.AKATSUKI) FirstRun.shot("r37_theme_${m.name.lowercase()}")
        }
        Log.i("YuR37Theme", "R37_THEME_RESULT bad=$bad amoled=$amoled tv=${Edition.isTv}")
        assertTrue("themes not drawn: $bad", bad.isEmpty())
    }
}
