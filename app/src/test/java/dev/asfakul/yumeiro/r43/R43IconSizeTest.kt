/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r43

import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.YuIconDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r43 size audit: one app icon at AnymeX / Zangetsu's 20 dp on compact phones, 24 dp on TV / standard. */
class R43IconSizeTest {
    private val main = File("src/main/java/dev/asfakul/yumeiro").takeIf { it.exists() } ?: File("app/src/main/java/dev/asfakul/yumeiro")

    @Test fun a_defaultGlyphMatchesBenchmarks() {
        assertEquals(20.dp, YuIconDefaults.size(compact = true))
        assertEquals(24.dp, YuIconDefaults.size(compact = false))
    }

    /** Every phone screen draws its icons through the app icon, never Material's 24 dp default directly. */
    @Test fun b_noScreenUsesMaterialIconDirectly() {
        val offenders = main.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "YuIcon.kt" }
            .filter { f ->
                val t = f.readText()
                t.contains(Regex("^import androidx\\.compose\\.material3\\.Icon$", RegexOption.MULTILINE)) ||
                    t.contains("androidx.compose.material3.Icon(")
            }.map { it.name }.toList()
        assertTrue("material3.Icon used directly in $offenders", offenders.isEmpty())
    }

    /** The default is appended after the caller's modifier, so a size the caller set still wins. */
    @Test fun c_callerSizeWins() {
        val t = File(main, "ui/components/YuIcon.kt").readText()
        assertTrue(t.contains("modifier.size(YuIconDefaults.size(UiScale.compact))"))
    }

    /** AnymeX header buttons are 40 dp: the glass disc is 40 dp with an 18 dp glyph, touch area kept at 44 dp. */
    @Test fun d_glassHeaderButton40() {
        val t = File(main, "ui/components/MTTopBar.kt").readText()
        assertTrue(t.contains("size: Int = 40,"))
        assertTrue(t.contains(".size(maxOf(size, 44).dp)"))
    }
}
