/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.navigation

/**
 * r31 corrections items 13 and 15: what a tap on the fixed Yumix or Music tab does.
 *
 * Item 13 (bug): YouTube, Gallery and Live TV open in the Yumix slot, and Audio, YouTube Music and the
 * Mix are views of the Music page. When the person pins one of them as its own bar link, that link
 * switched the shared source of the tab, so a later tap on Yumix still showed YouTube (same for
 * Gallery, Audio and Online music). A pinned page is its own destination: tapping the fixed tab brings
 * the tab's own page back.
 *
 * Item 15: Yumix tapped while the Yumix feed is already on screen scrolls it to the very top.
 *
 * Pure (no Compose, no Android): unit tested in GroupR31cNavTest.
 */
object TabIsolation {
    private const val P = NavPrefs.SHORTCUT_PREFIX

    /** The bar link that owns Videos source [tag], or null when the source is Yumix itself. */
    private fun videoLink(tag: String): List<String> = when (tag) {
        "youtube" -> listOf(P + NavPrefs.Shortcut.YOUTUBE.id)
        "device" -> listOf(P + NavPrefs.Shortcut.DEVICE_VIDEOS.id)
        "live" -> listOf(P + NavPrefs.Shortcut.LIVE.id, P + NavPrefs.Shortcut.NETWORK_STREAM.id)
        else -> emptyList()
    }

    /**
     * Yumix tab tapped while the Videos slot shows [sourceTag]: "online" when that source is pinned as
     * its own link (so Yumix must show its feed again), null to keep the slot as it is (an unpinned
     * YouTube / Gallery / Live TV keeps the slot, r31 §4 dynamic slot).
     */
    fun yumixSource(sourceTag: String, items: List<String>): String? =
        if (videoLink(sourceTag).any { it in items }) "online" else null

    /** The bar link that owns Music mode [key]. */
    private fun musicLink(key: String): String? = when (key) {
        "device" -> P + NavPrefs.Shortcut.AUDIO.id
        "online" -> P + NavPrefs.Shortcut.YTMUSIC.id
        "mix" -> P + NavPrefs.Shortcut.MIX.id
        else -> null
    }

    /**
     * Music tab tapped while the page shows mode [key]: the mode to switch to when [key] belongs to a
     * pinned link, else null. [tabMode] is the Music tab's own mode (item 3: online, or what the person
     * picked in the Online / Offline sheet). Never returns a mode that is itself pinned elsewhere unless
     * it is the tab's own mode.
     */
    fun musicMode(key: String, items: List<String>, tabMode: String = "online"): String? {
        val link = musicLink(key) ?: return null
        if (link !in items || key == tabMode) return null
        return tabMode
    }

    /**
     * Item 15: is a tap on the Yumix tab a re-tap of the Yumix feed on screen? True only on the pager
     * host (no sub-page), with the Videos page showing and the Yumix (online) source in the slot.
     */
    fun isRetap(navRoute: String?, pagerRoute: String?, sourceTag: String, onSubPage: Boolean): Boolean =
        !onSubPage && navRoute == Screen.Home.route && pagerRoute == Screen.Videos.route && sourceTag == "online"
}
