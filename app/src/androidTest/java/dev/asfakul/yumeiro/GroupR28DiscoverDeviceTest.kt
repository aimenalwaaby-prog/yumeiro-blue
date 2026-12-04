/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 8 on a real device with the build's own Cloud settings (no test server): All-Time Greats, Streaming
 * Services, Hot Right Now and Genres load. Before the fix the live Worker answered these with 404/400 and every shelf
 * stayed on "Yumeiro Cloud didn't answer".
 */
@RunWith(AndroidJUnit4::class)
class GroupR28DiscoverDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun log(s: String) = Log.i("YuR28Disc", s)
    private fun count(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size

    @Test fun a_hubAnswersEveryDiscoverShelf() {
        HubDiscover.baseForTest = null
        HubDiscover.clearCache()
        val hot = runBlocking { HubDiscover.shelf("hot_today") }?.items?.size ?: -1
        val greats = runBlocking { HubDiscover.shelf("top_movies") }?.items?.size ?: -1
        val services = runBlocking { HubDiscover.providers("US") }?.size ?: -1
        val genre = runBlocking { HubDiscover.page(HubDiscover.Query("movie", HubDiscover.Sort.POPULAR, genres = listOf(28))) }?.items?.size ?: -1
        log("GR28_DISC hot=$hot greats=$greats services=$services genre=$genre")
        assertTrue("Hot right now: $hot", hot > 0)
        assertTrue("All-time greats: $greats", greats > 0)
        assertTrue("Streaming services: $services", services > 0)
        assertTrue("Genres (discover): $genre", genre > 0)
    }

    @Test fun b_yumixDiscoverShelvesShowPosters() {
        HubDiscover.baseForTest = null
        FirstRun.toTabs(rule)
        rule.waitUntil(30_000) { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.scrollTo(rule, "quick_card_hues")
        FirstRun.tapVisible(rule, "quick_card_hues")
        rule.waitUntil(60_000) { count("online_home_list") > 0 }
        for (tag in listOf("discover_row_hot", "discover_services", "discover_genres", "discover_row_top_all")) {
            val seen = runCatching {
                rule.waitUntil(60_000) { FirstRun.scrollTo(rule, tag); count(tag) > 0 }
                // Loaded = the shelf is there and no shelf on screen shows the error card.
                rule.waitUntil(60_000) { count("discover_shelf_error") == 0 }
                true
            }.getOrDefault(false)
            FirstRun.shot("gr28disc_" + tag.removePrefix("discover_"))
            log("GR28_DISC shelf $tag shown=$seen errors=${count("discover_shelf_error")}")
            assertTrue("$tag did not load · ${FirstRun.onScreen(rule)}", seen)
        }
        log("GR28_DISC_RESULT PASS")
    }
}
