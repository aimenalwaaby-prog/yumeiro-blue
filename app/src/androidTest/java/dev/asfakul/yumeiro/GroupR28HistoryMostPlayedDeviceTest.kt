/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.PlayCounts
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineKind
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 40: clearing the history (or removing a title from it) must also take it out of Home › Most played.
 * Before, play counts were never cleared: Most played kept showing titles the user had just deleted.
 * Log tag YuR28Hist.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28HistoryMostPlayedDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR28Hist", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("gr28hist_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private val api = "Yu History Fixture"
    private fun detail(n: Int) = OnlineDetail(
        api = api, url = "https://hist.example/title/$n", name = "History Fixture $n", kind = OnlineKind.MOVIE, type = "Movie",
        posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = null, year = null,
        tags = emptyList(), durationMin = null, score = null, contentRating = null, playData = "https://hist.example/title/$n",
        episodes = emptyMap(), seasonNames = emptyMap(), recommendations = emptyList(),
    )
    private fun onlineTag(n: Int) = "home_most_ONLINE:" + "$api|https://hist.example/title/$n"
    private val ytId = "yuHistFix01"
    private val ytTag = "home_most_YOUTUBE:$ytId"

    /** Two Yumix titles in history, each played (as the player records them), and one YouTube video. */
    private fun watchSome() {
        OnlineHistory.ensureLoaded(ctx)
        PlayCounts.ensureLoaded(ctx)
        for (n in 1..2) {
            val d = detail(n)
            OnlineHistory.record(ctx, d, "", null, 120_000, 600_000)
            repeat(60 - n * 10) { PlayCounts.record(ctx, PlayCounts.Kind.ONLINE, "${d.api}|${d.url}", d.name, d.api, null, api = d.api, url = d.url, adult = false) }
        }
        val yt = dev.asfakul.yumeiro.youtube.YtItem(ytId, "https://www.youtube.com/watch?v=$ytId", "History Fixture clip", "Channel")
        dev.asfakul.yumeiro.youtube.YtHistory.record(ctx, yt)
        repeat(30) { PlayCounts.record(ctx, PlayCounts.Kind.YOUTUBE, ytId, yt.title, yt.channel, null) }
        log("plays ${PlayCounts.entries.value.map { it.key + "=" + it.count }}")
    }

    private fun home() {
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, FirstRun.navTag(rule, "nav_tab_yumix")); rule.waitForIdle()
    }

    private fun mostPlayedShows(tag: String): Boolean {
        if (!has(tag)) runCatching { FirstRun.scrollTo(rule, "home_most_played") }
        if (!has(tag)) runCatching { rule.onAllNodesWithTag("home_most_played", true)[0].performScrollToNode(androidx.compose.ui.test.hasTestTag(tag)) }
        return has(tag)
    }

    @Before fun setUp() { FirstRun.dismissPrompts(rule) }

    /** Settings › Privacy › Clear watch history (the real buttons) empties Most played of every video kind. */
    @Test fun a_clearWatchHistoryEmptiesMostPlayed() {
        watchSome()
        home()
        wait("the played title in Most played", 60_000) { mostPlayedShows(onlineTag(1)) }
        wait("the YouTube clip in Most played") { mostPlayedShows(ytTag) }
        FirstRun.shot("gr28hist_a_before")

        FirstRun.tapVisible(rule, "topbar_settings_action")
        wait("Settings") { has("settings_home") }
        FirstRun.tapVisible(rule, "settings_cat_privacy")
        wait("the Privacy page") { runCatching { FirstRun.scrollTo(rule, "privacy_clear_watch") }; has("privacy_clear_watch") }
        FirstRun.tapVisible(rule, "privacy_clear_watch")
        wait("the confirm") { has("privacy_confirm") }
        FirstRun.tapVisible(rule, "privacy_confirm")
        wait("history and plays cleared") {
            OnlineHistory.entries.value.none { it.api == api } && PlayCounts.entries.value.none { it.kind != PlayCounts.Kind.DEVICE && (it.api == api || it.id == ytId) }
        }

        // Back to the tabs the way a user does: Back out of Privacy and Settings (TV hides its rail on Settings pages,
        // run 46257661944 tv-api34: the tab bar never showed while Privacy was open).
        for (i in 0 until 4) {
            if (FirstRun.hasNav(rule, "nav_tab_yumix") && !has("settings_screen_root")) break
            androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle(); Thread.sleep(500)
        }
        home()
        rule.waitForIdle()
        Thread.sleep(1_000); rule.waitForIdle()
        FirstRun.shot("gr28hist_a_after")
        assertTrue("Most played still shows a cleared Yumix title · ${FirstRun.onScreen(rule)}", !mostPlayedShows(onlineTag(1)) && !mostPlayedShows(onlineTag(2)))
        assertTrue("Most played still shows a cleared YouTube video", !mostPlayedShows(ytTag))
        // Stays cleared after the app reads its files again.
        val saved = ctx.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(ctx, "play_counts"), Context.MODE_PRIVATE).getString("entries", "").orEmpty()
        assertTrue("the saved play counts still hold the cleared titles: $saved", !saved.contains("hist.example") && !saved.contains(ytId))
        log("GR28_HIST_RESULT_a PASS")
    }

    /** Removing one title from history (what the history page's Remove does) drops just that title; Undo brings it back. */
    @Test fun b_removingOneTitleDropsOnlyThatOne() {
        watchSome()
        home()
        wait("both titles in Most played", 60_000) { mostPlayedShows(onlineTag(1)) && mostPlayedShows(onlineTag(2)) }
        val key1 = OnlineHistory.entries.value.first { it.api == api && it.url.endsWith("/1") }.key
        var removed: OnlineHistory.Removed? = null
        rule.runOnUiThread { removed = OnlineHistory.removeWhere(ctx) { it.key == key1 } }
        rule.waitForIdle()
        wait("the removed title leaves Most played") { !mostPlayedShows(onlineTag(1)) }
        assertTrue("the other title stays", mostPlayedShows(onlineTag(2)))
        rule.runOnUiThread { OnlineHistory.restore(ctx, removed!!) }
        wait("Undo brings it back to Most played") { mostPlayedShows(onlineTag(1)) }
        // Clean up for the next test.
        rule.runOnUiThread { OnlineHistory.removeWhere(ctx) { it.api == api } }
        dev.asfakul.yumeiro.youtube.YtHistory.clear(ctx)
        log("GR28_HIST_RESULT_b PASS")
    }
}
