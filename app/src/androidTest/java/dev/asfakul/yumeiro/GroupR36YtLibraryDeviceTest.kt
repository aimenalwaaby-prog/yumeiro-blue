/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.youtube.YtChannelLaunch
import dev.asfakul.yumeiro.youtube.YtPlaylists
import dev.asfakul.yumeiro.youtube.YtSubs
import dev.asfakul.yumeiro.youtube.YtWatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r36 B7 (#74-7) on a device: Subscribe on a channel page, Save a video to a new playlist from the watch page,
 * then the YouTube page's Subscriptions chip lists the channel's videos and Playlists › Play all plays the
 * playlist in order (the watch page shows "1 / n"). Needs network to YouTube.
 */
@RunWith(AndroidJUnit4::class)
class GroupR36YtLibraryDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val url = "https://www.youtube.com/@GoogleDevelopers"

    private fun log(s: String) = Log.i("R36YTLIB", s)
    private fun visible(tag: String): Int {
        val root = rule.onAllNodes(isRoot(), true).fetchSemanticsNodes().maxByOrNull { it.size.height } ?: return 0
        return runCatching {
            rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().count { n ->
                val b = n.boundsInRoot
                b.width > 1f && b.height > 1f && b.top >= -1f && b.bottom <= root.size.height + 1f
            }
        }.getOrDefault(0)
    }
    private fun waitVisible(tag: String, ms: Long) = runCatching { rule.waitUntil(ms) { visible(tag) > 0 }; true }.getOrDefault(false)
    private fun tap(tag: String) { rule.onAllNodesWithTag(tag, true)[0].performClick(); rule.waitForIdle() }
    private fun wipe() {
        ctx.deleteSharedPreferences(Profiles.prefsName(ctx, "yt_library"))
        YtSubs.unloadForTests(); YtPlaylists.unloadForTests()
    }

    @Before fun clean() = wipe()
    @After fun done() = wipe()

    @Test fun subscribeSaveAndPlayAPlaylist() {
        FirstRun.toTabs(rule)
        rule.runOnUiThread { YtChannelLaunch.open(url, "Google for Developers") }
        assertTrue("channel page · ${FirstRun.onScreen(rule)}", waitVisible("youtube_channel_subscribe", 30_000))
        tap("youtube_channel_subscribe")
        rule.waitUntil(5_000) { YtSubs.isSubscribed(ctx, url) }
        FirstRun.shot("r36_ytlib_1_subscribed")
        log("subscribed ${YtSubs.load(ctx)}")

        assertTrue("channel videos", waitVisible("youtube_card", 60_000))
        val tv = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        if (tv) {
            // r36 R4: TV has no watch page (full-screen player); Save is a long OK press on the card.
            rule.onAllNodesWithTag("youtube_card", true)[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick)
            rule.waitForIdle()
        } else {
            FirstRun.tapVisible(rule, "youtube_card")
            assertTrue("watch page", waitVisible("yt_watch_save", 30_000))
            assertTrue("subscribed shows under the video too", waitVisible("yt_watch_subscribe", 10_000))
            tap("yt_watch_save")
        }
        // The low-RAM phone (api33, 2 GB) can take a while to lay out the sheet while it collects memory.
        val sheet = waitVisible("yt_save_new_playlist", 25_000)
        if (!sheet) { FirstRun.shot("r36_ytlib_fail_save_sheet"); log("no save sheet · ${FirstRun.onScreen(rule)}") }
        assertTrue("Save to playlist sheet · ${FirstRun.onScreen(rule)}", sheet)
        FirstRun.shot("r36_ytlib_2_save_sheet")
        tap("yt_save_new_playlist")
        assertTrue("name dialog", waitVisible("yt_playlist_name_input", 10_000))
        rule.onAllNodesWithTag("yt_playlist_name_input", true)[0].performTextInput("R36 list")
        tap("yt_playlist_name_ok")
        rule.waitUntil(5_000) { YtPlaylists.load(ctx).singleOrNull()?.items?.size == 1 }
        val saved = YtPlaylists.load(ctx).single()
        assertEquals("R36 list", saved.name)
        log("saved ${saved.items.map { it.id }}")

        // Back to the YouTube page (watch page → channel → feed).
        var presses = 0
        while (presses < 4 && visible("youtube_chips") == 0) { FirstRun.shell("input keyevent 4"); presses++; Thread.sleep(1_500); rule.waitForIdle() }
        assertTrue("YouTube page chips · ${FirstRun.onScreen(rule).take(600)}", waitVisible("youtube_chips", 15_000))
        assertTrue("Subscriptions chip", waitVisible("youtube_chip_subs", 10_000))
        tap("youtube_chip_subs")
        assertTrue("the channel in the row", waitVisible("youtube_sub_0", 10_000))
        assertTrue("its new videos", waitVisible("youtube_card", 60_000))
        FirstRun.shot("r36_ytlib_3_subscriptions")

        tap("youtube_chip_playlists")
        assertTrue("the playlist", waitVisible("youtube_playlist_0", 10_000))
        tap("youtube_playlist_0")
        assertTrue("Play all", waitVisible("youtube_playlist_play_all", 10_000))
        FirstRun.shot("r36_ytlib_4_playlist")
        tap("youtube_playlist_play_all")
        rule.waitUntil(30_000) { YtWatch.state.value?.queue?.size == 1 }
        assertEquals(saved.items.first().id, YtWatch.state.value?.item?.id)
        assertEquals("R36 list", YtWatch.state.value?.queueName)
        Thread.sleep(2_000)
        FirstRun.shot("r36_ytlib_5_playing")
        log("R36YTLIB_RESULT PASS")
    }
}
