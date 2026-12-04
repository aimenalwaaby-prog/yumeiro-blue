/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * r34 item 11: page moves waited on the render thread (the glass backdrop blur re-ran at full resolution on every
 * frame the page under it moved). Every backdrop blur in the app must blur a reduced-size copy.
 */
class GlassBlurScaleTest {
    private val root = File("src/main/java/dev/asfakul/yumeiro")

    @Test fun glassBlursAReducedCopy() {
        val src = File(root, "ui/theme/LiquidGlass.kt").readText()
        val scale = Regex("""const val INPUT_SCALE\s*=\s*([0-9.]+)f\s*/\s*([0-9.]+)f""").find(src)
        assertTrue("LiquidGlass.INPUT_SCALE missing", scale != null)
        val v = scale!!.groupValues[1].toFloat() / scale.groupValues[2].toFloat()
        assertTrue("blur input scale $v must be at most 0.5", v <= 0.5f)
        assertTrue("InputScale must be HazeInputScale.Fixed(INPUT_SCALE)", src.contains("HazeInputScale.Fixed(INPUT_SCALE)"))
    }

    @Test fun everyHazeEffectSetsTheScale() {
        val bad = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            val t = f.readText()
            Regex("""hazeEffect\(""").findAll(t).mapNotNull { m ->
                val block = t.substring(m.range.first, minOf(t.length, m.range.first + 700))
                if (block.contains("inputScale = ") ) null else "${f.name}@${t.substring(0, m.range.first).count { it == '\n' } + 1}"
            }.toList()
        }.toList()
        assertTrue("hazeEffect without a reduced inputScale: $bad", bad.isEmpty())
    }
}
