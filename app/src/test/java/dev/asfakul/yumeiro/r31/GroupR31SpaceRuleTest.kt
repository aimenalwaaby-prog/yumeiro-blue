/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r31 §3/§5 as a source guard: the Videos source switch is gone, the Yumix logo opens Space. */
class GroupR31SpaceRuleTest {
    private val main = File("src/main/java/dev/asfakul/yumeiro")

    @Test fun a_noVideoSourceSwitch() {
        val hits = main.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> f.readText().let { "VideoSourceSwitch(" in it || "\"video_source_switch\"" in it } }.map { it.name }.toList()
        assertTrue("Videos source switch still in: $hits", hits.isEmpty())
    }

    @Test fun b_logoOpensSpace() {
        val app = File(main, "ui/screens/MTPlayerApp.kt").readText()
        assertTrue("Yumix title must be the logo", "titleIsLogo = barTitle == null && tabRoute == Screen.Videos.route" in app)
        assertTrue("Space sheet not shown from the app", "SpaceSheet(" in app && "spaceOpen = true" in app)
        assertFalse("Videos still has a source label", "Screen.Videos.route -> videoSource.label" in app)
    }
}
