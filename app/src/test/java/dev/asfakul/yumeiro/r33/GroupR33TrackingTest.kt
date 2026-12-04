/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.tracking.TrackerLists.Kind
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** r33 item 23: every tracker's list answer becomes the same entries, and Library › Tools opens them. */
@RunWith(RobolectricTestRunner::class)
class GroupR33TrackingTest {
    @Test fun aniListCollectionKeepsEachTitleOnce() {
        val o = JSONObject("""{"data":{"MediaListCollection":{"lists":[
            {"entries":[{"status":"CURRENT","progress":3,"media":{"id":1,"episodes":12,"seasonYear":2024,"title":{"userPreferred":"A"},"coverImage":{"large":"https://x/a.jpg"}}},
                        {"status":"REPEATING","progress":1,"media":{"id":2,"episodes":null,"title":{"userPreferred":"B"},"coverImage":{}}}]},
            {"entries":[{"status":"CURRENT","progress":3,"media":{"id":1,"episodes":12,"title":{"userPreferred":"A"}}}]}]}}}""")
        val e = TrackerLists.parseAniList(o, manga = false)
        assertEquals(listOf("A", "B"), e.map { it.title })
        assertEquals(Status.CURRENT, e[0].status); assertEquals(3, e[0].progress); assertEquals(12, e[0].total)
        assertEquals("https://x/a.jpg", e[0].poster); assertEquals(2024, e[0].year); assertEquals(Kind.ANIME, e[0].kind)
        assertEquals(Status.REPEATING, e[1].status); assertNull(e[1].total); assertNull(e[1].poster)
        assertEquals("rewatching counts under Watching", 2, TrackerLists.counts(e)[Status.CURRENT])
        assertEquals(2, TrackerLists.filter(e, Status.CURRENT).size)
    }

    @Test fun myAnimeListStatusesMap() {
        val o = JSONObject("""{"data":[
            {"node":{"id":5,"title":"M","main_picture":{"medium":"m.jpg","large":"l.jpg"},"num_chapters":100,"start_date":"2019-04-01"},"list_status":{"status":"reading","num_chapters_read":40}},
            {"node":{"id":6,"title":"N"},"list_status":{"status":"plan_to_read"}},
            {"node":{"id":7,"title":"O"},"list_status":{"status":"on_hold"}},
            {"node":{"id":8,"title":"P"},"list_status":{"status":"what"}}]}""")
        val e = TrackerLists.parseMal(o, manga = true)
        assertEquals(listOf(Status.CURRENT, Status.PLANNING, Status.PAUSED), e.map { it.status })
        assertEquals(40, e[0].progress); assertEquals(100, e[0].total); assertEquals("l.jpg", e[0].poster); assertEquals(2019, e[0].year)
        assertEquals(Kind.MANGA, e[0].kind)
    }

    @Test fun simklAllItemsCoverShowsAnimeAndMovies() {
        val o = JSONObject("""{"shows":[{"status":"watching","watched_episodes_count":4,"total_episodes_count":10,"show":{"title":"S","year":2020,"poster":"12/abc","ids":{"simkl":11}}}],
            "anime":[{"status":"hold","show":{"title":"An","ids":{"simkl":12}}}],
            "movies":[{"status":"plantowatch","movie":{"title":"Mo","ids":{"simkl":13}}}]}""")
        val e = TrackerLists.parseSimkl(o)
        assertEquals(setOf("S", "An", "Mo"), e.map { it.title }.toSet())
        val s = e.first { it.title == "S" }
        assertEquals("https://simkl.in/posters/12/abc_m.jpg", s.poster); assertEquals(4, s.progress); assertEquals(10, s.total)
        assertEquals(Status.PAUSED, e.first { it.title == "An" }.status)
        assertEquals(Status.PLANNING, e.first { it.title == "Mo" }.status)
    }

    @Test fun traktWatchlistAndHistory() {
        val w = TrackerLists.parseTraktWatchlist(JSONArray("""[{"type":"show","show":{"title":"T","year":2021,"ids":{"trakt":1}}},{"type":"movie","movie":{"title":"F","ids":{"trakt":2}}}]"""))
        assertEquals(listOf(Status.PLANNING, Status.PLANNING), w.map { it.status })
        val h = TrackerLists.parseTraktWatched(JSONArray("""[{"plays":5,"show":{"title":"T","aired_episodes":10,"ids":{"trakt":1}}},{"plays":1,"movie":{"title":"F","ids":{"trakt":2}}}]"""))
        assertEquals(Status.CURRENT, h[0].status); assertEquals(Status.COMPLETED, h[1].status)
        assertTrue("watchlist and history ids never collide", (w + h).map { it.id }.toSet().size == 4)
    }

    @Test fun kitsuLibraryJoinsIncludedMedia() {
        val o = JSONObject("""{"data":[{"id":"e1","attributes":{"status":"current","progress":2,"reconsuming":false},"relationships":{"anime":{"data":{"type":"anime","id":"7"}}}},
            {"id":"e2","attributes":{"status":"planned","progress":0},"relationships":{"anime":{"data":{"type":"anime","id":"8"}}}}],
            "included":[{"id":"7","type":"anime","attributes":{"canonicalTitle":"K","episodeCount":13,"posterImage":{"small":"s.jpg","medium":"m.jpg"},"startDate":"2016-01-01"}}]}""")
        val e = TrackerLists.parseKitsu(o, manga = false)
        assertEquals("an entry without its media is skipped", 1, e.size)
        assertEquals("K", e[0].title); assertEquals("m.jpg", e[0].poster); assertEquals(13, e[0].total); assertEquals(2016, e[0].year)
    }

    @Test fun libraryToolsOpenTheTrackingPage() {
        val sc = File("src/main/java/dev/asfakul/yumeiro/ui/screens/library/LibraryShortcuts.kt").readText()
        assertTrue(sc.contains("\"lib_sc_tracking\""))
        val app = File("src/main/java/dev/asfakul/yumeiro/ui/screens/MTPlayerApp.kt").readText()
        assertTrue(app.contains("onOpenTracking = { navigateSub(Screen.TrackedLists.route) }"))
        assertTrue(app.contains("TrackedListsScreen("))
    }
}
