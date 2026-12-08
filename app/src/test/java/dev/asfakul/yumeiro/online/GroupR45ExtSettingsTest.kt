/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r45 (owner message 18): an extension's settings, opened by the user, are never hidden by the pop-up guard. */
class GroupR45ExtSettingsTest {
    @Test fun windowsRightAfterTheSettingsPressAreTheUsers() {
        assertTrue(ExtensionPopups.userRequested("a", "a", now = 100, until = 5_200, userWindowOpen = false))
        // Its own follow-up dialogs (pickers, "unsaved changes") while the settings window is still open.
        assertTrue(ExtensionPopups.userRequested("a", "a", now = 60_000, until = 5_200, userWindowOpen = true))
    }

    @Test fun otherExtensionsAndLaterWindowsAreStillJudged() {
        assertFalse(ExtensionPopups.userRequested("b", "a", now = 100, until = 5_200, userWindowOpen = true))
        assertFalse(ExtensionPopups.userRequested("a", "a", now = 6_000, until = 5_200, userWindowOpen = false))
        assertFalse(ExtensionPopups.userRequested("a", null, now = 100, until = 5_200, userWindowOpen = false))
    }

    @Test fun eclipsiasSettingsTextReadsAsPromotionalWhichIsWhyTrustIsNeeded() {
        // Device run 48129851487: the guard called Eclipsia's settings window (a list of providers) promotional and
        // concealed it. A list that names a provider such as "Telegram" is enough for that on its own.
        val snap = ExtensionPopups.Snapshot(texts = listOf("CATEGORIES", "Misc.", "Telegram", "PROVIDERS"), hasInput = false, hasWeb = false)
        assertEquals(ExtensionPopups.Kind.PROMOTIONAL, ExtensionPopups.classify(snap))
    }

    @Test fun everySettingsPathUsesTheOneOpener() {
        val src = File("src/main/java/dev/asfakul/yumeiro").walkTopDown().filter { it.extension == "kt" }
        val raw = src.filter { f -> f.readText().contains("open(host)") }.map { it.name }.toList()
        assertTrue("settings opened without ExtensionSetup.openSettings: $raw", raw.isEmpty())
        val screen = File("src/main/java/dev/asfakul/yumeiro/ui/screens/online/ExtensionsScreen.kt").readText()
        assertTrue(screen.contains("ExtensionSetup.openSettings(context, ext.key, open)"))
    }
}
