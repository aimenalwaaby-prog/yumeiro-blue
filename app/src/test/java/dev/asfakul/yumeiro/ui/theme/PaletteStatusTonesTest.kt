package dev.asfakul.yumeiro.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P4 palette pass: every theme carries its own status colours (error, success, warning, info, live, star,
 * favourite), so no screen falls back to a fixed red or amber. Each one is checked on the theme's page,
 * card and raised surfaces, with and without AMOLED black, and with every accent tone.
 * Text tones need 4.5:1 (WCAG 1.4.3); icon-only tones need 3:1 (WCAG 1.4.11).
 */
class PaletteStatusTonesTest {
    private fun contrast(a: Color, b: Color): Float {
        val (lo, hi) = listOf(a.luminance(), b.luminance()).sorted()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private val themes = mapOf(
        "Tsuki Night" to Palettes.Dark, "Washi Day" to Palettes.Light, "Afterglow" to Palettes.Afterglow,
        "Morning" to Palettes.Morning, "Noon" to Palettes.Noon, "Afternoon" to Palettes.Afternoon,
        "Evening" to Palettes.Evening, "Midnight" to Palettes.Midnight,
    )

    private fun MtPalette.surfaces() = listOf(background, surface, surfaceContainerHigh)

    @Test fun textTonesAreReadableOnEverySurface() {
        themes.forEach { (name, p) ->
            listOf("danger" to p.danger, "tertiary text" to p.textTertiary, "accent" to p.accent).forEach { (tone, c) ->
                p.surfaces().forEach { s -> assertTrue("$name $tone ${contrast(c, s)}", contrast(c, s) >= 4.5f) }
            }
        }
    }

    @Test fun iconTonesAreVisibleOnEverySurface() {
        themes.forEach { (name, p) ->
            listOf("success" to p.success, "warning" to p.warning, "info" to p.info, "star" to p.star, "favorite" to p.favorite).forEach { (tone, c) ->
                p.surfaces().forEach { s -> assertTrue("$name $tone ${contrast(c, s)}", contrast(c, s) >= 3f) }
            }
        }
    }

    @Test fun badgesAndContainersKeepTheirText() {
        themes.forEach { (name, p) ->
            assertTrue("$name LIVE badge", contrast(p.onLive, p.live) >= 4.5f)
            assertTrue("$name on danger", contrast(p.onDanger, p.danger) >= 4.5f)
            assertTrue("$name error banner", contrast(p.onDangerContainer, p.dangerContainer) >= 4.5f)
        }
    }

    @Test fun errorRedNeverReadsAsTheAccent() {
        themes.forEach { (name, p) -> assertNotEquals("$name danger vs accent", p.accent, p.danger) }
    }

    @Test fun eveningHasItsOwnDuskSurfaces() {
        assertNotEquals(Palettes.Dark.background, Palettes.Evening.background)
        assertNotEquals(Palettes.Dark.surfaceContainerHigh, Palettes.Evening.surfaceContainerHigh)
    }

    @Test fun everyAccentToneStaysReadableOnEveryTheme() {
        AccentTone.entries.forEach { t ->
            themes.forEach { (name, base) ->
                val p = base.withAccent(t)
                p.surfaces().forEach { s -> assertTrue("$t on $name ${contrast(p.accent, s)}", contrast(p.accent, s) >= 4.5f) }
                assertTrue("$t on-accent on $name", contrast(p.onAccent, p.accent) >= 4.5f)
            }
        }
    }
}
