/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.MtPalette
import dev.asfakul.yumeiro.ui.theme.Yume

/** Test tag on every [YuSheet]; device and unit tests look for it to prove a popup is a sheet. */
const val YU_SHEET_TAG = "yu_sheet"

/**
 * r31 §2, the modal rule: every popup in Yumeiro is this one bottom sheet. It slides up over a scrim, has a
 * rounded top and the moon drag handle (none on TV, a remote can't drag), and closes by swipe, a tap outside
 * or Back, all with the same Material sheet motion. Full-screen pages and system dialogs are the only
 * exceptions (see SheetRuleTest's allowlist).
 *
 * The parameter list matches Material's `ModalBottomSheet` so a call site switches by changing the name.
 * Styling parameters ([shape], [containerColor], [scrimColor], [dragHandle]) are accepted for that drop-in
 * use and ignored on purpose: one modal style for the whole app. A caller that must keep the player's dark
 * look passes [palette] instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YuSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") scrimColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") dragHandle: Any? = Unit,
    palette: MtPalette = LocalMtPalette.current,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    /** r41 item 62: false for sheets that preview the picture behind them (picture and subtitle look). */
    frost: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalMtPalette provides palette) {
        val handleH = remember { androidx.compose.runtime.mutableIntStateOf(0) }
        // r41 item 62: frosted glass for every modal. On Android 12+ with cross-window blur on (the system turns it
        // off in battery saver and on some GPUs) the page behind the sheet is blurred by the window manager and
        // the sheet turns see-through glass over it; otherwise the denser glass from before stays.
        val frosted = remember { androidx.compose.runtime.mutableStateOf(false) }
        // The page's colour (a title's poster) tints the glass a little, so a sheet belongs to the page it opened on.
        val ambient = dev.asfakul.yumeiro.ui.theme.LocalAmbientColor.current?.value
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            // r31c items 2 + 11: the one modal style, liquid glass (see-through sheet fill and the glass rim).
            // r32 item 19: no rim on this modifier. Material places the sheet (its drag offset) after it, so a
            // border here stayed at the top of the screen: two long vertical lines and a stray edge over the
            // page behind every sheet. The rim is drawn inside the sheet instead (sheetRim).
            modifier = modifier.testTag(YU_SHEET_TAG),
            sheetState = sheetState,
            shape = Yume.shapeSheet,
            containerColor = YuSheetDefaults.container(palette, frosted.value, ambient),
            contentColor = palette.textPrimary,
            tonalElevation = 0.dp,
            scrimColor = Color.Black.copy(alpha = YuSheetDefaults.scrim(palette.isDark, frosted.value)),
            dragHandle = sheetDragHandle()?.let { handle -> @Composable { Box(Modifier.onSizeChanged { handleH.intValue = it.height }) { handle() } } },
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = dismissOnBackPress,
                shouldDismissOnClickOutside = dismissOnClickOutside,
            ),
        ) {
            if (frost) FrostBehind(sheetState, frosted)
            Column(Modifier.fillMaxWidth().sheetRim({ handleH.intValue }, palette), content = content)
        }
    }
}

/**
 * r32 item 19: the sheet's glass rim, drawn from the content (it moves with the sheet). It starts above the
 * content by the drag handle's height and runs past the bottom, so the sheet's own clip leaves one clean
 * outline: the rounded top and the two sides, no bottom edge and no second line.
 */
internal fun Modifier.sheetRim(handleHeight: () -> Int, palette: MtPalette): Modifier = drawBehind {
    val w = dev.asfakul.yumeiro.ui.theme.LiquidGlass.Rim.toPx()
    val top = -handleHeight().toFloat()
    val outline = Yume.shapeSheet.createOutline(
        androidx.compose.ui.geometry.Size(size.width - w, size.height - top + w * 8), layoutDirection, this)
    // r41 item 62: a specular liquid edge (bright where the light catches the rounded top, fading down the sides).
    val brush = dev.asfakul.yumeiro.ui.theme.GlassStyle.rimBrush(palette, 0f, minOf(size.height - top, 220.dp.toPx()))
    translate(left = w / 2, top = top + w / 2) {
        drawOutline(outline, brush, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
    }
}

/** A sheet state that refuses to hide by swipe or tap outside (used when a dialog asked not to be dismissed). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberLockedSheetState(locked: Boolean): SheetState {
    // The state is created once; read the latest lock through an updated state so a sheet can unlock later.
    val lock = androidx.compose.runtime.rememberUpdatedState(locked)
    return rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !lock.value || it != SheetValue.Hidden })
}

/**
 * Drop-in for Material's `DropdownMenu` (same main parameters): the menu opens as a [YuSheet] instead of a
 * floating popup, so every menu follows the modal rule. When [expanded] turns false the sheet slides out
 * before it leaves the screen. Anchor-only parameters are accepted and ignored. Pair it with [YuMenuItem]
 * (DropdownMenuItem caps its width at 280dp, which looks cut off in a full-width sheet).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YuMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") offset: DpOffset = DpOffset(0.dp, 0.dp),
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var shown by remember { mutableStateOf(expanded) }
    LaunchedEffect(expanded) {
        if (expanded) shown = true
        else if (shown) { runCatching { state.hide() }; shown = false }
    }
    if (!shown) return
    YuSheet(onDismissRequest = onDismissRequest, sheetState = state) {
        Column(
            modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp),
        ) {
            if (title != null) {
                val p = LocalMtPalette.current
                androidx.compose.material3.Text(
                    title, color = p.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            content()
        }
    }
}

/**
 * Drop-in for Material's `DropdownMenuItem` inside a [YuMenu]: a full-width 56dp row (thumb-sized, TV focusable)
 * with the same slots. [colors] is honoured when a caller tints an item (e.g. a red "Delete").
 */
@Composable
fun YuMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp),
) {
    val p = LocalMtPalette.current
    val textColor = colors?.let { if (enabled) it.textColor else it.disabledTextColor } ?: if (enabled) p.textPrimary else p.textTertiary
    val iconColor = colors?.let { if (enabled) it.leadingIconColor else it.disabledLeadingIconColor } ?: if (enabled) p.textSecondary else p.textTertiary
    val trailColor = colors?.let { if (enabled) it.trailingIconColor else it.disabledTrailingIconColor } ?: iconColor
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = SheetItemMinHeight)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides iconColor) { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { leadingIcon() } }
            Spacer(Modifier.size(16.dp))
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalContentColor provides textColor) {
                ProvideTextStyle(TextStyle(color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)) { text() }
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.size(12.dp))
            CompositionLocalProvider(LocalContentColor provides trailColor) { trailingIcon() }
        }
    }
}

/** Menu rows are thumb-sized (Material touch target 48dp, plus breathing room). */
private val SheetItemMinHeight: Dp = 56.dp

/** The one modal fill (r31c items 2 + 11), shared by every sheet, menu and dialog. */
object YuSheetDefaults {
    fun container(
        p: MtPalette, frosted: Boolean = false, ambient: Color? = null,
        strength: dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength = dev.asfakul.yumeiro.ui.theme.GlassStyle.strength.value,
    ): Color = dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(
        p, dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.SHEET, blur = frosted, strength = strength, ambient = ambient,
        dim = scrim(p.isDark, frosted),
    )

    /** The dim behind a sheet; with the backdrop frosted a lighter dim is enough to set the sheet apart. */
    fun scrim(dark: Boolean, frosted: Boolean): Float = if (frosted) (if (dark) 0.50f else 0.30f) else (if (dark) 0.56f else 0.40f)

    /** r41 item 62: how far the page behind a modal is blurred (Settings > Appearance > Glass). */
    val FrostRadius get() = dev.asfakul.yumeiro.ui.theme.GlassStyle.sheetBlur(dev.asfakul.yumeiro.ui.theme.GlassStyle.strength.value)
}

/**
 * r41 item 62: blurs whatever is behind this sheet's window (Android 12+, WindowManager cross-window blur), easing in
 * as the sheet rises and out as it leaves. [frosted] reports whether the blur is really on, so the sheet's fill
 * can thin out only when there is a blur behind it (text keeps 4.5:1 either way, GroupR31cGlassTest).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrostBehind(sheetState: SheetState, frosted: androidx.compose.runtime.MutableState<Boolean>) {
    if (android.os.Build.VERSION.SDK_INT < 31) return
    val view = androidx.compose.ui.platform.LocalView.current
    val window = remember(view) { dialogWindow(view) } ?: return
    val ctx = view.context
    val wm = remember(ctx) { ctx.getSystemService(android.view.WindowManager::class.java) }
    val strength by dev.asfakul.yumeiro.ui.theme.GlassStyle.strength
    val allowed = remember(ctx, strength) { dev.asfakul.yumeiro.ui.theme.LiquidGlass.blurAllowed(ctx) && dev.asfakul.yumeiro.ui.theme.GlassStyle.blurs(strength) }
    androidx.compose.runtime.DisposableEffect(wm, allowed) {
        val listener = java.util.function.Consumer<Boolean> { on -> frosted.value = on && allowed }
        if (allowed && wm != null) wm.addCrossWindowBlurEnabledListener(listener) else frosted.value = false
        onDispose { if (allowed && wm != null) wm.removeCrossWindowBlurEnabledListener(listener) }
    }
    val radiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { YuSheetDefaults.FrostRadius.roundToPx() }
    val leaving = sheetState.targetValue == SheetValue.Hidden && sheetState.currentValue != SheetValue.Hidden
    val target = if (frosted.value && !leaving) radiusPx.toFloat() else 0f
    val r by androidx.compose.animation.core.animateFloatAsState(target, androidx.compose.animation.core.tween(220), label = "frost")
    androidx.compose.runtime.LaunchedEffect(Unit) {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
    }
    androidx.compose.runtime.SideEffect {
        val lp = window.attributes
        val px = r.toInt()
        if (lp.blurBehindRadius != px) { lp.blurBehindRadius = px; window.attributes = lp }
    }
}

/** The window of the dialog this view is in (Material's sheet and Compose dialogs both provide it). */
private fun dialogWindow(view: android.view.View): android.view.Window? {
    var v: android.view.ViewParent? = view.parent
    if (view is androidx.compose.ui.window.DialogWindowProvider) return view.window
    while (v != null) {
        if (v is androidx.compose.ui.window.DialogWindowProvider) return v.window
        v = v.parent
    }
    return null
}
