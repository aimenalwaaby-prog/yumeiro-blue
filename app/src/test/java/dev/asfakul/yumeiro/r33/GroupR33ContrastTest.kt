/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.ui.theme.Palettes
import dev.asfakul.yumeiro.ui.theme.withAccent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r33 item 32: text colour matches every theme background; no white-only ink on theme surfaces. */
class GroupR33ContrastTest {
    private val themes = listOf(Palettes.Dark, Palettes.Light, Palettes.Afterglow, Palettes.Morning, Palettes.Noon, Palettes.Afternoon, Palettes.Evening, Palettes.Midnight)
    private val main = File("src/main/java/dev/asfakul/yumeiro")
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    @Test fun a_everyThemeEveryAccentEverySurface() {
        val fails = mutableListOf<String>()
        for (base in themes) for (tone in AccentTone.entries) {
            val p = base.withAccent(tone)
            val surfaces = mapOf("background" to p.background, "surface" to p.surface, "container" to p.surfaceContainer,
                "containerHigh" to p.surfaceContainerHigh, "glass" to p.glass.compositeOver(p.background))
            for ((sn, s) in surfaces) {
                if (contrast(p.textPrimary, s) < 4.5f) fails += "${tone.name}/${p.isDark} primary on $sn"
                if (contrast(p.textSecondary, s) < 4.5f) fails += "${tone.name}/${p.isDark} secondary on $sn"
                if (contrast(p.textTertiary, s) < 3f) fails += "${tone.name}/${p.isDark} tertiary on $sn"
            }
            if (contrast(p.onAccent, p.accent) < 4.5f) fails += "${tone.name}/${p.isDark} onAccent"
        }
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    @Test fun b_noWhiteInkOnThemeSurfaces() {
        val guide = File(main, "ui/screens/settings/UserGuide.kt").readText()
        assertTrue(guide.contains("background(LocalMtPalette.current.textPrimary.copy(alpha = alpha))"))
        assertFalse(guide.contains("clip(yuRound(14)).background(Color.White.copy(alpha = 0.06f))"))
        assertFalse(guide.contains("background(Color.White.copy(alpha = 0.08f)).padding(8.dp)"))
        val step = File(main, "ui/screens/settings/SettingsDesign.kt").readText()
        assertFalse(step.contains("color = Color(0xFF15120C)"))
        assertFalse(File(main, "ui/screens/equalizer/EqualizerScreen.kt").readText().contains("Color(0x33FFFFFF)"))
        for (f in listOf("ui/screens/intel/ForYou.kt", "ui/screens/online/PosterActions.kt"))
            assertFalse("$f focus ring", File(main, f).readText().contains("Modifier.border(2.dp, Color.White, yuRound(14))"))
        assertFalse(File(main, "ui/screens/online/OnlineDetailScreen.kt").readText().contains("watched -> Color.White.copy(alpha = 0.04f)"))
    }
}
