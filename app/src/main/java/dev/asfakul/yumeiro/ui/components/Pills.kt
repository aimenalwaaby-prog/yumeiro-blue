/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.theme.ChipSelectedColor
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnChipSelectedColor
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Filter pill: 34dp capsule (r33 item 25: 36 -> 34); selected = signature gold with dark onAccent ink (readable contrast), idle = glass. */
@Composable
fun FilterPill(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "",
    icon: ImageVector? = null,
) {
    val shape = yuRound(18)
    Row(
        modifier = modifier
            .height(32.dp) // r41 item 53 (was 34)
            .clip(shape)
            .then(
                if (selected) Modifier.background(dev.asfakul.yumeiro.ui.theme.rememberSignatureBrush(), shape)
                else Modifier.background(GlassFill, shape).border(1.dp, TextPrimary.copy(alpha = 0.07f), shape)
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.onAccent else TextPrimary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.onAccent else TextPrimary, maxLines = 1)
    }
}

/** Horizontally scrolling pill tabs replacing Material tab rows across the app. */
@Composable
fun PillTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        if (selectedIndex in tabs.indices) runCatching { state.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0)) }
    }
    LazyRow(
        state = state,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(tabs, key = { i, _ -> i }) { index, title ->
            TabPill(title, index == selectedIndex, "${tagPrefix}_$index") { if (index != selectedIndex) onSelect(index) }
        }
    }
}

/**
 * r33 item 28: one tab pill for every scrolling tab row — the picked tab fills with the theme colour (same as the
 * sliding [SegmentedTabs] pill and the title-page tabs), the rest are glass with a faint theme-colour edge.
 */
@Composable
fun TabPill(label: String, selected: Boolean, testTag: String, onClick: () -> Unit) {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val reduced = reducedMotion()
    val bg by androidx.compose.animation.animateColorAsState(if (selected) p.accent else dev.asfakul.yumeiro.ui.theme.AccentGlass.fill(p),
        androidx.compose.animation.core.tween(if (reduced) 0 else 180), label = "tab_pill")
    val shape = yuRound(20)
    Box(
        Modifier.height(36.dp).clip(shape).background(bg, shape) // r41 item 53 (was 40)
            .border(1.dp, if (selected) androidx.compose.ui.graphics.Color.Transparent else dev.asfakul.yumeiro.ui.theme.AccentGlass.rim(p), shape)
            .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp).testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) p.onAccent else p.textPrimary, fontSize = 12.5.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
    }
}
