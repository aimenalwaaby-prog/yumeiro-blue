/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.icons.HugeIcons

/**
 * r31 §4: the first bar item as it looks for [slotSource] (see [NavActive.slotSource]). Same route
 * and test tag (it is one slot); the label and icon say what is really open in it.
 */
fun yumixSlotItem(base: BottomNavItem, slotSource: String): BottomNavItem = when (slotSource) {
    "youtube" -> base.copy(label = tr(R.string.youtube, "YouTube"), selectedIcon = HugeIcons.YoutubeDuo, unselectedIcon = HugeIcons.Youtube)
    "device" -> base.copy(label = tr(R.string.gallery, "Gallery"), selectedIcon = HugeIcons.Image01Duo, unselectedIcon = HugeIcons.Image01)
    "live" -> base.copy(label = tr(R.string.live_tv, "Live TV"), selectedIcon = HugeIcons.Tv01Duo, unselectedIcon = HugeIcons.Tv01)
    else -> base
}
