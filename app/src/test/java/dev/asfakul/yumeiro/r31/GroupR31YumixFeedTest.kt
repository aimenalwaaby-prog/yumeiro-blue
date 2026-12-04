/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.sources.hub.YumeiroHub
import dev.asfakul.yumeiro.ui.screens.online.YumixYouTube
import dev.asfakul.yumeiro.youtube.YtItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r31 §3 / §6 (C2c): the Yumix feed's YouTube sections, its Yumeiro gate and its section order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR31YumixFeedTest {
    private fun yt(id: String, music: Boolean = false, live: Boolean = false) =
        YtItem(id, "https://www.youtube.com/watch?v=$id", "t$id", "c", music = music, live = live)

    @Test fun a_eachRowFollowsTheLastOfItsKind() {
        val h = listOf(yt("live1", live = true), yt("song1", music = true), yt("vid1"), yt("song2", music = true))
        assertEquals("vid1", YumixYouTube.seed(h, music = false)?.id)
        assertEquals("song1", YumixYouTube.seed(h, music = true)?.id)
        assertNull("no history, no row", YumixYouTube.seed(emptyList(), music = true))
    }

    @Test fun b_rowDropsLiveRepeatsAndTheSeed() {
        val rel = listOf(yt("a"), yt("seed"), yt("a"), yt("b", live = true)) + (1..20).map { yt("x$it") }
        val shown = YumixYouTube.shown(rel, "seed")
        assertEquals(YumixYouTube.ROW_MAX, shown.size)
        assertEquals("a", shown.first().id)
        assertTrue(shown.none { it.live || it.id == "seed" })
        assertEquals(shown.size, shown.map { it.id }.toSet().size)
    }

    @Test fun c_yumixWaitsForTheYumeiroSwitch() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        try {
            YumeiroHub.setEnabled(ctx, false)
            assertFalse("switched off: Yumix shows only the ask", YumeiroHub.switchedOn(ctx))
            YumeiroHub.setEnabled(ctx, true)
            assertTrue(YumeiroHub.switchedOn(ctx))
        } finally {
            YumeiroHub.setEnabled(ctx, true)
        }
    }

    @Test fun d_sectionsFollowTheSpecOrder() {
        // The feed's own list keys, in the order OnlineHomeScreen adds them.
        val rel = "src/main/java/dev/asfakul/yumeiro/ui/screens/online/OnlineHomeScreen.kt"
        val src = (java.io.File(rel).takeIf { it.exists() } ?: java.io.File("app/$rel")).readText()
        val order = listOf("st.item(\"hero\")", "st.item(\"continue\")", "st.item(\"latest\")", "st.item(\"upcoming_entry\")",
            "st.item(\"for_you_", "st.item(\"feed_label\")", "st.item(\"discover_bar\")", "st.item(\"grp_", "st.item(\"yumix_youtube\")",
            "st.item(\"yumix_ytmusic\")", "st.item(\"explore_h\")")
        val at = order.map { k -> src.indexOf(k).also { assertTrue("$k is in the feed", it >= 0) } }
        assertEquals("banner, resume, latest, coming up, picks, genres/services, source rows, YouTube, YT Music", at.sorted(), at)
    }
}
