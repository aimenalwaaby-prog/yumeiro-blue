package dev.asfakul.yumeiro.r37

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.theme.LaunchLook
import dev.asfakul.yumeiro.ui.theme.Palettes
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import dev.asfakul.yumeiro.ui.theme.Yumekage
import dev.asfakul.yumeiro.ui.theme.previewPaletteFor
import dev.asfakul.yumeiro.ui.theme.withAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r37 item 1 (owner): the Yumekage set — 19 themes, each its own palette, all readable. */
class YumekageThemesTest {
    private val names = listOf("Yumekage", "Kurotsuki", "Getsuga", "Yamigetsu", "Reikage", "Yumejin", "Kurogami", "Shingetsu",
        "Tenebane", "Yumetsura", "Raigetsu", "Akatsuki", "Tsukiyomi", "Yorutsuki", "Kuroyume", "Getsumei", "Yamikage", "Tsukikage", "Yumeakuma")
    private val set = ThemeMode.entries.filter { it.yumekage }
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    @Test fun nineteenThemesInTheOwnersOrder() {
        assertEquals(names, set.map { it.label })
        assertEquals(19, Yumekage.byMode.size)
        assertTrue(set.all { Yumekage.of(it) != null })
    }

    @Test fun everyThemeIsItsOwnPalette() {
        val all = set.map { Yumekage.of(it)!! }
        assertEquals(19, all.map { it.background to it.accent }.toSet().size)
        all.forEach { assertNotEquals(Palettes.Dark.accent, it.accent) }
    }

    @Test fun savedChoiceComesBackAndPreviewIsTheTheme() {
        set.forEach { m ->
            assertEquals(m, ThemeSettings.modeFrom(m.name))
            assertEquals(Yumekage.of(m), previewPaletteFor(m, false, Palettes.Light))
            assertTrue(LaunchLook.isDark(m, false, 12))
        }
    }

    @Test fun readableWithEveryAccentOnEverySurface() {
        val fails = mutableListOf<String>()
        for (m in set) for (tone in AccentTone.entries) {
            val p = Yumekage.of(m)!!.withAccent(tone)
            val surfaces = mapOf("background" to p.background, "surface" to p.surface, "container" to p.surfaceContainer,
                "containerHigh" to p.surfaceContainerHigh, "glass" to p.glass.compositeOver(p.background))
            for ((sn, s) in surfaces) {
                if (contrast(p.textPrimary, s) < 4.5f) fails += "${m.label}/${tone.name} primary on $sn"
                if (contrast(p.textSecondary, s) < 4.5f) fails += "${m.label}/${tone.name} secondary on $sn"
                if (contrast(p.textTertiary, s) < 4.5f) fails += "${m.label}/${tone.name} tertiary on $sn"
                if (contrast(p.accent, s) < 4.5f) fails += "${m.label}/${tone.name} accent on $sn"
                if (contrast(p.danger, s) < 4.5f) fails += "${m.label}/${tone.name} danger on $sn"
            }
            if (contrast(p.onAccent, p.accent) < 4.5f) fails += "${m.label}/${tone.name} onAccent"
            if (p.accent == p.danger) fails += "${m.label} danger reads as accent"
        }
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }
}
