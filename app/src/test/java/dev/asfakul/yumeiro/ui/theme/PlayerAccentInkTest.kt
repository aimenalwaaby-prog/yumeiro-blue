package dev.asfakul.yumeiro.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r34 item 17: Player > Subtitles > "Load from file" had unreadable text on light themes. The player draws
 * over video with a dark palette that keeps the light theme's accent, but kept the dark theme's ink on it.
 * Every accent fill inside the player (buttons, selected chips) must read at WCAG AA (4.5:1).
 */
class PlayerAccentInkTest {
    private fun contrast(a: Color, b: Color): Float {
        val (lo, hi) = listOf(a.luminance(), b.luminance()).sorted()
        return (hi + 0.05f) / (lo + 0.05f)
    }
    private val lightApps: List<Pair<String, MtPalette>> =
        AccentTone.entries.map { "Light+${it.name}" to Palettes.Light.withAccent(it) } +
            // Material You light schemes: a few typical wallpaper primaries.
            listOf(0xFF6750A4, 0xFF006A6A, 0xFF8B5000, 0xFF3A6A1E, 0xFFB3261E, 0xFF2C5FB0).map {
                "You#${java.lang.Long.toHexString(it)}" to Palettes.Light.copy(accent = Color(it), accentBright = Color(it))
            }

    @Test fun inkOnTheAccentReadsInThePlayer() {
        for ((name, app) in lightApps) {
            val p = playerPaletteFor(app)
            val c = contrast(p.accent, p.onAccent)
            assertTrue("$name: button text on accent is ${"%.2f".format(c)}:1", c >= 4.5)
            val chip = contrast(p.chipSelected, p.onChipSelected)
            assertTrue("$name: selected chip text is ${"%.2f".format(chip)}:1", chip >= 4.5)
        }
    }

    @Test fun darkThemesAreUntouched() {
        val d = Palettes.Dark.withAccent(AccentTone.AO)
        assertTrue(playerPaletteFor(d) === d)
    }
}
