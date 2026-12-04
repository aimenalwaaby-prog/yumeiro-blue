/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31c

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.ToolLooks
import dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * r31 corrections group O (item 5): Yumeiro Space and Live TV › Tools share one decorated tile (the stable Space
 * seal), every tool has its own traditional hue and kanji, and the brand services wear their real mark and colour.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR31cSpaceTest {
    private val traditional = setOf(ToolLooks.KOBAI, ToolLooks.SHU, ToolLooks.FUJI, ToolLooks.YAMABUKI, ToolLooks.WAKATAKE, ToolLooks.SORA, ToolLooks.AI, ToolLooks.SEIJI)
    private val brands = mapOf(
        "youtube" to (R.drawable.ic_brand_youtube to ToolLooks.YOUTUBE_RED),
        "ytmusic" to (R.drawable.ic_brand_ytmusic to ToolLooks.YOUTUBE_RED),
        "telegram" to (R.drawable.ic_brand_telegram to ToolLooks.TELEGRAM_BLUE),
        "reddit" to (R.drawable.ic_brand_reddit to ToolLooks.REDDIT_ORANGE),
    )
    private fun src(path: String) = File("src/main/java/dev/asfakul/yumeiro/$path").readText()

    @Test fun a_everyToolHasItsOwnDecoratedLook() {
        Shortcut.entries.forEach { s ->
            val look = ToolLooks.of(s.id)
            assertNotNull("${s.id} has a kanji stamp", look.kanji)
            if (s.id in brands) return@forEach
            assertTrue("${s.id} uses a traditional hue", look.hue in traditional)
            assertNull("${s.id} is not a brand", look.brand)
        }
        // Not one colour for all: the stable Space told tools apart by hue.
        assertTrue(Shortcut.entries.map { ToolLooks.of(it.id).hue }.toSet().size >= 8)
    }

    @Test fun b_brandsWearTheirRealMark() {
        brands.forEach { (id, v) ->
            val look = ToolLooks.of(id)
            assertEquals("$id real mark", v.first, look.brand)
            assertEquals("$id brand colour", v.second, look.hue)
        }
        listOf("ic_brand_youtube", "ic_brand_ytmusic").forEach {
            val xml = File("src/main/res/drawable/$it.xml").readText()
            assertTrue("$it credits its CC0 source", xml.contains("Simple Icons") && xml.contains("CC0"))
        }
    }

    @Test fun c_liveToolsShareTheSpaceLooks() {
        assertEquals(ToolLooks.of("websites"), ToolLooks.ofLive("stream_websites"))
        assertEquals(ToolLooks.of("telegram"), ToolLooks.ofLive("stream_telegram"))
        assertEquals(ToolLooks.of("reddit"), ToolLooks.ofLive("stream_reddit"))
        assertEquals(ToolLooks.of("market"), ToolLooks.ofLive("market_entry"))
        val tags = Regex("LiveTool\\(\"([a-z_]+)\"").findAll(src("ui/screens/stream/StreamScreen.kt")).map { it.groupValues[1] }.toList()
        assertTrue("found the Live TV tools", tags.size >= 10)
        tags.forEach { t ->
            val look = ToolLooks.ofLive(t)
            assertNotNull("$t has a kanji stamp", look.kanji)
        }
        assertEquals("each Live TV tool has its own look entry", tags.size, tags.count { it in src("ui/components/ToolLook.kt") })
    }

    @Test fun d_oneTileForSpaceAndLiveTv() {
        val space = src("ui/space/SpaceSheet.kt")
        val live = src("ui/screens/stream/LiveTvHub.kt")
        assertTrue("Space draws ToolTile", space.contains("ToolTile(") && space.contains("ToolLooks.of(s.id)"))
        assertTrue("Live TV draws ToolTile", live.contains("components.ToolTile("))
        assertTrue("the old accent-tint tile is gone", !space.contains("private fun SpaceTile("))
        assertTrue("no hashed colours for tools", !src("ui/screens/stream/StreamScreen.kt").contains("liveHue(\""))
    }
}
