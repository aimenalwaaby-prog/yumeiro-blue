/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Yumeiro palette ("Tsuki" design system: sumi-ink neutrals + one moonlight accent). Every screen reads colors through the
 * composable accessors below, so the whole UI follows the active theme mode.
 */
data class MtPalette(
    val isDark: Boolean,
    val accent: Color,
    val accentBright: Color,
    val accent2: Color,
    val onAccent: Color,
    val background: Color,
    val surface: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    /** Page background gradient (top → middle → bottom). */
    val bgTop: Color = background,
    val bgMid: Color = background,
    val bgBottom: Color = background,
    /** Bottom navigation bar fill. */
    val navBar: Color = surface,
    /** Translucent "glass" fill for cards, pills and round icon buttons. */
    val glass: Color = textPrimary.copy(alpha = 0.08f),
    /** Floating mini player fill + its content color. */
    val miniPlayer: Color = surfaceContainerHigh,
    val onMiniPlayer: Color = textPrimary,
    /** Selected filter pill fill + text. */
    val chipSelected: Color = textPrimary,
    val onChipSelected: Color = background,
    /** The 夢色 backdrop scene this theme paints behind every page (see DreamBackdrop.kt). */
    val scene: DreamScene = if (isDark) DreamScene.TSUKI else DreamScene.WASHI,
    // ---- Status colours (P4 palette pass) -------------------------------------------------
    // One set per theme so errors, warnings, live badges and toasts never fall back to a fixed
    // colour. Every text tone is >= 4.5:1 on background, surface and surfaceContainerHigh; icon
    // tones are >= 3:1 (checked for every theme, see docs in the audit repo).
    /** Errors and destructive actions (also MaterialTheme.colorScheme.error). */
    val danger: Color = if (isDark) Color(0xFFFF8A80) else Color(0xFFB3261E),
    val onDanger: Color = if (isDark) Color(0xFF2A0B08) else Color.White,
    /** Soft fill behind an error banner, with its text colour. */
    val dangerContainer: Color = if (isDark) Color(0xFF3A1A1A) else Color(0xFFFBE3DF),
    val onDangerContainer: Color = if (isDark) Color(0xFFFFD9D4) else Color(0xFF5C1310),
    val success: Color = if (isDark) Color(0xFF7FD6A0) else Color(0xFF1E7A4C),
    val warning: Color = if (isDark) Color(0xFFFFB36B) else Color(0xFF8F5200),
    val info: Color = if (isDark) Color(0xFF8EC5FF) else Color(0xFF1F5FBF),
    /** LIVE badges: a solid red that keeps white text at >= 4.5:1. */
    val live: Color = if (isDark) Color(0xFFD33A41) else Color(0xFFD12F3A),
    val onLive: Color = Color.White,
    /** Rating stars and favourite hearts. */
    val star: Color = if (isDark) Color(0xFFFFC94D) else Color(0xFF9C6410),
    val favorite: Color = if (isDark) Color(0xFFFF7A99) else Color(0xFFB8245A),
)

/** Pale moonlight "spark" used for live badges, sparkles and focus rings. */
val SparkCyan = Color(0xFFFFE2A8)

/** Brand colors (logo): moonlight gold on sumi ink. */
val BrandGold = Color(0xFFF5C46B)
val BrandAmber = Color(0xFFD9963F)
val BrandInk = Color(0xFF0E0E11)
// Legacy names kept for older call sites; they now resolve to the single-hue brand family.
val BrandViolet = BrandAmber
val BrandPink = BrandGold
val BrandDeep = Color(0xFF1C1C21)
val BrandCyan = Color(0xFFFFE2A8)
val BrandCoral = Color(0xFFE8A35A)

val LocalMtPalette = staticCompositionLocalOf { Palettes.Dark }

// ---- Accessors used by every screen ---------------------------------------------------------
val SpotifyGreen: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.accent
/** Errors and destructive actions, from the active theme (same colour as colorScheme.error). */
val DangerTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.danger
/** Healthy / working state (status dots, success messages). */
val SuccessTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.success
/** Warnings. */
val WarningTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.warning
/** Neutral information. */
val InfoTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.info
/** Rating star. */
val StarTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.star
/** Favourite heart. */
val FavoriteTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.favorite
/** Star / heart drawn on a dark scrim over artwork: the dark-theme tone even in light themes. */
val StarOnImage: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.let { if (it.isDark) it.star else Palettes.Dark.star }
val FavoriteOnImage: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.let { if (it.isDark) it.favorite else Palettes.Dark.favorite }
/** LIVE badge fill (text on it is [OnLiveTone]). */
val LiveTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.live
val OnLiveTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.onLive
/** Soft error banner fill and its text. */
val DangerContainerTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.dangerContainer
val OnDangerContainerTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.onDangerContainer
/**
 * Surfaces drawn over video. The player runs inside [ForceDarkTheme], so these are the dark palette's own
 * surfaces with the user's accent: one panel colour for side panels and player messages, and one
 * accent-tinted card for Up Next / Resume (replaces the fixed violet #2C2452).
 */
val PlayerPanelTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.surfaceContainer.copy(alpha = 0.95f)
val PlayerCardTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.let { lerp(it.surfaceContainerHigh, it.accent, 0.16f) }
/** Pastel accent tints (settings categories, chips) deepened on light themes so icons stay legible. */
@Composable @ReadOnlyComposable
fun Color.legibleOnTheme(): Color = if (LocalMtPalette.current.isDark) this else androidx.compose.ui.graphics.lerp(this, Color(0xFF1A1208), 0.42f)
val WarnTone: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.warning
val SpotifyGreenBright: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.accentBright
val AccentSecondary: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.accent2
val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.onAccent
val DarkBackground: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.background
val DarkSurface: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.surface
val DarkSurfaceContainer: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.surfaceContainer
val DarkSurfaceContainerHigh: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.surfaceContainerHigh
val DarkSurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.surfaceVariant
val DarkOutline: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.outline
val DarkOutlineVariant: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.outlineVariant
val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.textPrimary
val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.textSecondary
val TextTertiary: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.textTertiary
val GlassFill: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.glass
/** Text / hairline colour on pages (white on dark themes, ink on light ones). Use instead of Color.White off-video. */
val PageInk: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.textPrimary
val TrackCardOverlay: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.accent.copy(alpha = 0.18f)
val PlayerScrim: Color @Composable @ReadOnlyComposable get() = LocalMtPalette.current.background.copy(alpha = 0.92f)

/** Gives palettes without a hand-tuned gradient a soft accent-tinted one. */
fun MtPalette.withAutoGradient(): MtPalette = copy(
    bgTop = lerp(background, accent, if (isDark) 0.22f else 0.12f),
    bgMid = background,
    bgBottom = if (isDark) lerp(background, Color.Black, 0.35f) else lerp(background, Color.White, 0.6f),
    navBar = if (isDark) lerp(background, Color.Black, 0.25f) else surface,
    glass = textPrimary.copy(alpha = if (isDark) 0.10f else 0.06f),
    miniPlayer = if (isDark) lerp(surfaceContainerHigh, accent, 0.12f).copy(alpha = 0.97f) else surface,
    onMiniPlayer = textPrimary,
    chipSelected = textPrimary,
    onChipSelected = background,
)

object Palettes {
    /**
     * "Tsuki Night" (月夜) — the signature dark theme. Neutral sumi-ink surfaces (no tinted
     * purple), a single moonlight-gold accent and its deeper amber tone. Colour on the page comes
     * from the content itself (ambient glow from the current artwork), not from a rainbow of brand
     * hues. Tuned for WCAG AA on every text tier.
     */
    val Dark = MtPalette(
        isDark = true,
        accent = Color(0xFFF5C46B), accentBright = Color(0xFFFFDB94), accent2 = Color(0xFFD9963F), onAccent = Color(0xFF1C1407),
        background = Color(0xFF0E0E11), surface = Color(0xFF16161A), surfaceContainer = Color(0xFF121215),
        surfaceContainerHigh = Color(0xFF1E1E23), surfaceVariant = Color(0xFF2A2A30),
        outline = Color(0xFF3A3A42), outlineVariant = Color(0xFF232328),
        textPrimary = Color(0xFFF4F4F6), textSecondary = Color(0xFFC4C4CC), textTertiary = Color(0xFF8F8F99),
        bgTop = Color(0xFF18171C), bgMid = Color(0xFF0E0E11), bgBottom = Color(0xFF09090B),
        navBar = Color(0xF5141418), glass = Color(0x12FFFFFF),
        miniPlayer = Color(0xF71C1C21), onMiniPlayer = Color.White,
        chipSelected = Color(0xFFF5C46B), onChipSelected = Color(0xFF1C1407),
    )

    /** "Washi Day" (和紙) — the light theme: warm paper neutrals, deep amber accent. */
    val Light = MtPalette(
        isDark = false,
        accent = Color(0xFF8A5A00), accentBright = Color(0xFFB07A1C), accent2 = Color(0xFF6E4700), onAccent = Color.White,
        background = Color(0xFFF6F5F2), surface = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFEFEEEA),
        surfaceContainerHigh = Color(0xFFE8E6E1), surfaceVariant = Color(0xFFE1DFD9),
        outline = Color(0xFFD2CFC7), outlineVariant = Color(0xFFE6E4DE),
        textPrimary = Color(0xFF17161A), textSecondary = Color(0xFF4E4C55), textTertiary = Color(0xFF66646D),
        bgTop = Color(0xFFEFEBE2), bgMid = Color(0xFFF6F5F2), bgBottom = Color(0xFFFAF9F7),
        navBar = Color(0xF7FFFFFF), glass = Color(0xCCFFFFFF),
        miniPlayer = Color(0xF71A191E), onMiniPlayer = Color.White,
        chipSelected = Color(0xFF17161A), onChipSelected = Color.White,
    )

    /** Prototype "Afterglow" — warm editorial dark variant. */
    val Afterglow = MtPalette(
        isDark = true,
        accent = Color(0xFFE8743B), accentBright = Color(0xFFF29A6B), accent2 = Color(0xFF8F3E1F), onAccent = Color(0xFF1A0D08),
        background = Color(0xFF0C0B0A), surface = Color(0xFF161412), surfaceContainer = Color(0xFF12100E),
        surfaceContainerHigh = Color(0xFF1F1B18), surfaceVariant = Color(0xFF2A2420),
        outline = Color(0xFF3A322C), outlineVariant = Color(0xFF221D1A),
        textPrimary = Color(0xFFEDE8DF), textSecondary = Color(0xFFA39D92), textTertiary = Color(0xFF8F887E),
        bgTop = Color(0xFF3A1A0D), bgMid = Color(0xFF140D0A), bgBottom = Color(0xFF0C0B0A),
        navBar = Color(0xFF0A0908), glass = Color(0x14EDE8DF),
        miniPlayer = Color(0xF52A1A12), onMiniPlayer = Color(0xFFEDE8DF),
        chipSelected = Color(0xFFEDE8DF), onChipSelected = Color(0xFF0C0B0A),
        scene = DreamScene.AFTERGLOW,
        // Rose-red errors so they never read as the ember accent.
        danger = Color(0xFFFF7F86), onDanger = Color(0xFF2B0A0D), dangerContainer = Color(0xFF3B1719), onDangerContainer = Color(0xFFFFD7D9),
        success = Color(0xFF8CD3A0), warning = Color(0xFFF2C063), info = Color(0xFF9DBFE8), star = Color(0xFFF2C063), favorite = Color(0xFFFF8AA6),
    )

    // Time-of-day moods
    val Morning = Light.copy(   // 05–11: soft peach daylight
        accent = Color(0xFFB23F1A), accentBright = Color(0xFFFF8A65), accent2 = Color(0xFFF59E0B),
        background = Color(0xFFFFF8F4), surfaceContainer = Color(0xFFFFF0E8), surfaceContainerHigh = Color(0xFFFCE6DA),
        surfaceVariant = Color(0xFFF8E3D8), outline = Color(0xFFEBD3C6), outlineVariant = Color(0xFFF6E7DE),
        textPrimary = Color(0xFF241510), textSecondary = Color(0xFF6B5148), textTertiary = Color(0xFF7F635A),
        scene = DreamScene.MORNING,
        danger = Color(0xFFA81E2C), dangerContainer = Color(0xFFFBE0E0), onDangerContainer = Color(0xFF5A0F17),
        warning = Color(0xFF8A4E00), live = Color(0xFFC9233A), star = Color(0xFF9C5E0C), favorite = Color(0xFFB0245A),
    ).withAutoGradient()
    val Noon = Light.copy(      // 11–15: crisp, bright sky
        accent = Color(0xFF0A66B0), accentBright = Color(0xFF38A3F1), accent2 = Color(0xFF06B6D4),
        background = Color(0xFFF5FAFF), surfaceContainer = Color(0xFFEAF4FD), surfaceContainerHigh = Color(0xFFDDEDFB),
        surfaceVariant = Color(0xFFDCEAF7), outline = Color(0xFFC9DCEE), outlineVariant = Color(0xFFE3EEF8),
        textPrimary = Color(0xFF0F1B2A), textSecondary = Color(0xFF4B5C70), textTertiary = Color(0xFF56687C),
        scene = DreamScene.NOON,
        danger = Color(0xFFB42330), dangerContainer = Color(0xFFFCE2E4), onDangerContainer = Color(0xFF5C0E16),
        success = Color(0xFF17744A), warning = Color(0xFF8A5300), info = Color(0xFF0A66B0), live = Color(0xFFCC2436),
        star = Color(0xFF996100), favorite = Color(0xFFB3245C),
    ).withAutoGradient()
    val Afternoon = Light.copy( // 15–18: golden hour
        accent = Color(0xFF8C5911), accentBright = Color(0xFFD69E2E), accent2 = Color(0xFFE8613C),
        background = Color(0xFFFFFBF2), surfaceContainer = Color(0xFFFDF3DF), surfaceContainerHigh = Color(0xFFF9EACB),
        surfaceVariant = Color(0xFFF5E6C8), outline = Color(0xFFE8D6B0), outlineVariant = Color(0xFFF4E9D2),
        textPrimary = Color(0xFF221A0C), textSecondary = Color(0xFF65563A), textTertiary = Color(0xFF76664A),
        scene = DreamScene.AFTERNOON,
        danger = Color(0xFFB0262A), dangerContainer = Color(0xFFFBE2DC), onDangerContainer = Color(0xFF5A1210),
        success = Color(0xFF2A7445), warning = Color(0xFF8F4A00), info = Color(0xFF2E62B0), live = Color(0xFFC8282F),
        star = Color(0xFF94600F), favorite = Color(0xFFB02A5C),
    ).withAutoGradient()
    val Evening = Dark.copy(    // 18–22: Tsuki Night at dusk — the same moon gold over plum-violet ink
        background = Color(0xFF110E15), surface = Color(0xFF19151F), surfaceContainer = Color(0xFF15121A),
        surfaceContainerHigh = Color(0xFF221D2A), surfaceVariant = Color(0xFF2D2736),
        outline = Color(0xFF3D3548), outlineVariant = Color(0xFF251F2D),
        textPrimary = Color(0xFFF5F2F7), textSecondary = Color(0xFFCBC4D4), textTertiary = Color(0xFF9890A3),
        bgTop = Color(0xFF2A1A2E), bgMid = Color(0xFF110E15), bgBottom = Color(0xFF08070A),
        navBar = Color(0xF50F0C13), glass = Color(0x12F5F2F7), miniPlayer = Color(0xF7241F2C),
        scene = DreamScene.EVENING,
        danger = Color(0xFFFF8A8F), onDanger = Color(0xFF2B0A0F), dangerContainer = Color(0xFF3C1820), onDangerContainer = Color(0xFFFFD8DD),
        success = Color(0xFF86D7A8), info = Color(0xFFA9B8FF), favorite = Color(0xFFFF86B0),
    )
    val Midnight = Dark.copy(   // 22–05: deep navy, low glare
        accent = Color(0xFF7FA6FF), accentBright = Color(0xFF9DBBFF), accent2 = BrandCyan, onAccent = Color(0xFF05070D),
        background = Color(0xFF0B1020), surface = Color(0xFF111830), surfaceContainer = Color(0xFF0E1428),
        surfaceContainerHigh = Color(0xFF18213D), surfaceVariant = Color(0xFF1E2848),
        outline = Color(0xFF2A3658), outlineVariant = Color(0xFF18213D),
        textSecondary = Color(0xFFB8C2DC), textTertiary = Color(0xFF8F9AB8),
        bgTop = Color(0xFF1C2A5A), bgMid = Color(0xFF0B1020), bgBottom = Color(0xFF05070D),
        navBar = Color(0xFF070A14), miniPlayer = Color(0xF5222E58), onChipSelected = Color(0xFF0B1020),
        scene = DreamScene.MIDNIGHT,
        // Cool rose / mint status tones that sit with the navy instead of the warm Tsuki set.
        danger = Color(0xFFFF8FA3), onDanger = Color(0xFF2B0812), dangerContainer = Color(0xFF3A1830), onDangerContainer = Color(0xFFFFD9E0),
        success = Color(0xFF7EDCC0), warning = Color(0xFFFFC278), info = Color(0xFF9DBBFF), star = Color(0xFFFFD36B), favorite = Color(0xFFFF8FC0),
    )
}

/**
 * Round 9: one set of on/off toggle colours for the whole app. Material's defaults draw an
 * "off" switch as a pale thumb on a pale track in light themes (≈1.2:1, it looked disabled); here
 * the off thumb and border use the secondary text colour (≥3:1 against the track, WCAG 1.4.11),
 * and the "on" thumb uses the accent's own on-colour instead of a fixed black/white.
 */
@Composable
fun yumeSwitchColors(): androidx.compose.material3.SwitchColors {
    val p = LocalMtPalette.current
    return androidx.compose.material3.SwitchDefaults.colors(
        checkedThumbColor = p.onAccent, checkedTrackColor = p.accent, checkedBorderColor = p.accent,
        checkedIconColor = p.accent,
        uncheckedThumbColor = p.textSecondary, uncheckedTrackColor = p.surfaceVariant,
        uncheckedBorderColor = p.textSecondary.copy(alpha = 0.75f), uncheckedIconColor = p.surfaceVariant,
        disabledCheckedTrackColor = p.accent.copy(alpha = 0.38f), disabledCheckedThumbColor = p.onAccent.copy(alpha = 0.8f),
        disabledUncheckedThumbColor = p.textTertiary.copy(alpha = 0.5f), disabledUncheckedTrackColor = p.surfaceVariant.copy(alpha = 0.6f),
        disabledUncheckedBorderColor = p.textTertiary.copy(alpha = 0.3f),
    )
}
