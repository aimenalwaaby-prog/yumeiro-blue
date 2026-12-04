/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.tracking.TrackerLists
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r33 item 23 in the real app: Library › Tools › Tracking shows the signed-in trackers' own lists. AniList and
 * MyAnimeList are a local MockWebServer answering their real request shapes (GraphQL MediaListCollection, MAL
 * users/@me/animelist); the account tokens are test values written to the app's secret store and removed after.
 * Log tag YuR33Track; R33TRACK_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
class GroupR33TrackingDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val keys = listOf("anilist_token", "anilist_user", "mal_token", "mal_expires", "mal_refresh")
    private val saved = HashMap<String, String?>()

    private fun log(s: String) = Log.i("YuR33Track", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasLabel(t: String) = rule.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty()
    private fun settle(ms: Long = 700) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r33_track_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · asked=$asked · ${FirstRun.onScreen(rule)}", done)
    }

    private fun aniList(manga: Boolean): String {
        val kind = if (manga) "Manga" else "Anime"
        fun e(i: Int, status: String, progress: Int, total: Int) =
            """{"status":"$status","progress":$progress,"media":{"id":${if (manga) 900 + i else 100 + i},"episodes":${if (manga) "null" else total},"chapters":${if (manga) total else "null"},"seasonYear":2024,"title":{"userPreferred":"YuR $kind $status $i"},"coverImage":{"large":null}}}"""
        return """{"data":{"MediaListCollection":{"lists":[{"entries":[${e(1, "CURRENT", 3, 12)},${e(2, "CURRENT", 7, 24)},${e(3, "PLANNING", 0, 12)}]},{"entries":[${e(4, "COMPLETED", 12, 12)}]}]}}}"""
    }

    private val mal = """{"data":[{"node":{"id":5114,"title":"YuR MAL Watching","main_picture":null,"num_episodes":64},"list_status":{"status":"watching","num_episodes_watched":10}},
        {"node":{"id":1,"title":"YuR MAL Planned","num_episodes":26},"list_status":{"status":"plan_to_watch","num_episodes_watched":0}}],"paging":{}}"""

    @Before fun setUp() {
        keys.forEach { saved[it] = OnlineSettings.secret(it) }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val auth = request.headers["Authorization"].orEmpty()
                val body = when {
                    path == "/anilist" -> {
                        val q = request.body?.utf8().orEmpty()
                        asked += "anilist:" + (if (q.contains("\"MANGA\"")) "MANGA" else "ANIME") + ":" + (auth == "Bearer r33-anilist-test")
                        aniList(q.contains("\"MANGA\""))
                    }
                    path == "/mal/users/@me/animelist" -> { asked += "mal:" + (auth == "Bearer r33-mal-test"); mal }
                    else -> return MockResponse.Builder().code(404).body("{}").build()
                }
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()
            }
        }
        server.start()
        val base = "http://${server.hostName}:${server.port}"
        TrackerLists.hosts = TrackerLists.Hosts(anilist = "$base/anilist", mal = "$base/mal")
        TrackerLists.forget()
    }

    @After fun tearDown() {
        keys.forEach { OnlineSettings.setSecret(ctx, it, saved[it]) }
        TrackerLists.hosts = TrackerLists.Hosts(); TrackerLists.forget()
        runCatching { server.close() }
    }

    private fun openTracking() {
        FirstRun.toTabs(rule); settle()
        FirstRun.clickTag(rule, "nav_tab_library"); settle()
        wait("Library with its Tools icon") { has("library_tools_action") }
        FirstRun.clickTag(rule, "library_tools_action"); settle()
        wait("Tracking in Library tools") { has("lib_sc_tracking") }
        FirstRun.clickTag(rule, "lib_sc_tracking"); settle()
        wait("the Tracking page") { has("tracked_lists_screen") }
    }

    @Test fun a_signedInListsOpenFromLibrary() {
        OnlineSettings.setSecret(ctx, "anilist_token", "r33-anilist-test")
        OnlineSettings.setSecret(ctx, "anilist_user", "yur33")
        OnlineSettings.setSecret(ctx, "mal_token", "r33-mal-test")
        OnlineSettings.setSecret(ctx, "mal_expires", (System.currentTimeMillis() + 30L * 24 * 3600_000).toString())
        openTracking()
        wait("AniList watching list") { has("tracked_item") && hasLabel("YuR Anime CURRENT 1") && hasLabel("YuR Anime CURRENT 2") }
        assertTrue("not a planning title under Watching", !hasLabel("YuR Anime PLANNING 3"))
        assertTrue("progress 3 / 12 shown", hasLabel("3 / 12"))
        assertTrue("signed in with the account token", asked.contains("anilist:ANIME:true"))
        FirstRun.shot("r33_track_a_watching")
        FirstRun.clickTag(rule, "tracked_status_planning"); settle()
        wait("Planning list") { hasLabel("YuR Anime PLANNING 3") && !hasLabel("YuR Anime CURRENT 1") }
        FirstRun.clickTag(rule, "tracked_status_completed"); settle()
        wait("Completed list") { hasLabel("YuR Anime COMPLETED 4") }
        FirstRun.clickTag(rule, "tracked_kind_manga"); settle()
        wait("AniList manga list") { asked.contains("anilist:MANGA:true") && has("tracked_item") && hasLabel("YuR Manga COMPLETED 4") }
        FirstRun.shot("r33_track_a_manga")
        FirstRun.clickTag(rule, "tracked_service_mal"); settle()
        FirstRun.clickTag(rule, "tracked_kind_anime"); settle() // the Manga choice stays when the service changes
        FirstRun.clickTag(rule, "tracked_status_current"); settle()
        wait("MyAnimeList list") { asked.contains("mal:true") && hasLabel("YuR MAL Watching") && hasLabel("10 / 64") }
        FirstRun.shot("r33_track_a_mal")
        FirstRun.clickTag(rule, "tracked_item"); settle()
        wait("a tap searches the title in Yumix") { has("online_search_screen") }
        log("R33TRACK_RESULT_A PASS")
    }

    @Test fun b_notSignedInPointsToSettings() {
        keys.forEach { OnlineSettings.setSecret(ctx, it, null) }
        if (TrackerLists.signedIn().isNotEmpty()) { log("R33TRACK b skipped: other trackers signed in ${TrackerLists.signedIn()}"); return }
        openTracking()
        wait("the sign-in message") { has("tracked_sign_in") }
        FirstRun.shot("r33_track_b_signin")
        FirstRun.clickTag(rule, "tracked_sign_in_primary"); settle()
        wait("Settings › Tracking") { has("tracking_screen") }
        log("R33TRACK_RESULT_B PASS")
    }
}
