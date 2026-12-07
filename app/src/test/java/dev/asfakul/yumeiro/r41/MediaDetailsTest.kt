/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import dev.asfakul.yumeiro.meta.MediaDetailService
import dev.asfakul.yumeiro.meta.MediaDetailService.Candidate
import dev.asfakul.yumeiro.meta.MediaDetails
import dev.asfakul.yumeiro.meta.MediaDetails.Kind
import dev.asfakul.yumeiro.ui.screens.details.RichDetails
import dev.asfakul.yumeiro.ui.screens.details.RichTab
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * r41 item 63: rich media details. The fixtures are real answers (AniList, MangaDex, MangaBaka, December 2026) for
 * Solo Leveling and Demon Slayer, trimmed to a few entries, so the parsers are checked against what the services send.
 */
@RunWith(RobolectricTestRunner::class)
class MediaDetailsTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource("meta/r41/$name")!!.readText()
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val oldAni = MediaDetailService.aniList
    private val oldGet = MediaDetailService.httpGet
    private val oldHub = MediaDetailService.hubGet

    @Before fun setUp() {
        MediaDetailService.clearMemory(); MediaDetailService.spacingMs = 0
        java.io.File(ctx.filesDir, "media-details").deleteRecursively()
    }

    @After fun tearDown() {
        MediaDetailService.aniList = oldAni; MediaDetailService.httpGet = oldGet; MediaDetailService.hubGet = oldHub
        MediaDetailService.spacingMs = 900
    }

    @Test fun a_aniListAnime_everySectionMapped() {
        val d = MediaDetails.fromAniList(JSONObject(res("anilist_solo_leveling_anime.json")))!!
        assertEquals(Kind.ANIME, d.kind)
        assertEquals(151807, d.aniListId)
        assertEquals("TV", d.format)
        assertEquals("WEB_NOVEL", d.origin)
        assertNotNull(d.score); assertTrue(d.popularity!! > 100_000); assertTrue(d.favourites!! > 1_000)
        assertEquals("WINTER", d.season); assertEquals(2024, d.seasonYear)
        assertEquals(12, d.episodes)
        assertEquals("FINISHED", d.status)
        assertEquals("Solo Leveling", d.titles.english); assertNotNull(d.titles.romaji); assertNotNull(d.titles.native)
        assertTrue(d.genres.contains("Action"))
        assertTrue("tags ranked by relevance", d.tags.zipWithNext().all { (a, b) -> a.rank >= b.rank })
        assertTrue(d.rankings.any { it.type == "POPULAR" && it.allTime })
        assertTrue(d.rankings.first().allTime)
        assertTrue(d.characters.size >= 10)
        val jinwoo = d.characters.first()
        assertEquals("MAIN", jinwoo.role)
        assertNotNull("main character has a Japanese voice actor", jinwoo.voiceActor)
        assertTrue(d.staff.isNotEmpty())
        assertTrue(d.studios.contains("A-1 Pictures"))
        assertTrue(d.relations.isNotEmpty()); assertTrue(d.recommendations.size >= 5)
        assertTrue(d.relations.zipWithNext().all { (a, b) -> MediaDetails.relationOrder(a.relation) <= MediaDetails.relationOrder(b.relation) })
        assertFalse("no HTML left in the synopsis", d.synopsis!!.contains("<"))
        assertEquals("#35bbf1", d.color)
    }

    @Test fun b_aniListManga_chaptersVolumesAndKind() {
        val d = MediaDetails.fromAniList(JSONObject(res("anilist_solo_leveling_manga.json")))!!
        assertEquals(Kind.MANGA, d.kind)
        assertEquals(105398, d.aniListId)
        assertTrue(d.staff.any { it.role?.contains("Story") == true || it.role?.contains("Original") == true })
        assertTrue(d.relations.any { it.kind == Kind.ANIME })
        val novel = MediaDetails.fromAniList(JSONObject().put("id", 1).put("type", "MANGA").put("format", "NOVEL").put("title", JSONObject().put("romaji", "x")))!!
        assertEquals(Kind.NOVEL, novel.kind)
        assertNull("adult works are never shown", MediaDetails.fromAniList(JSONObject().put("id", 2).put("type", "ANIME").put("isAdult", true)))
    }

    @Test fun c_mangaDexAndMangaBaka_partialDetails() {
        val dex = JSONObject(res("mangadex_solo_leveling.json")).getJSONArray("data")
        val main = (0 until dex.length()).map { dex.getJSONObject(it) }.first { it.getJSONObject("attributes").optInt("year") == 2018 }
        val d = MediaDetails.fromMangaDex(main, Kind.MANGA)!!
        assertEquals(listOf("MangaDex"), d.sources)
        assertNotNull(d.titles.native)
        assertTrue(d.tags.isNotEmpty() || d.genres.isNotEmpty())
        assertTrue(d.staff.any { it.role == "Story" })
        val baka = JSONObject(res("mangabaka_solo_leveling.json")).getJSONArray("data").getJSONObject(0)
        val b = MediaDetails.fromMangaBaka(baka, Kind.MANGA)!!
        assertEquals(3397, b.mangaBakaId)
        assertEquals("AniList id from MangaBaka", 105398, b.aniListId)
        assertEquals("FINISHED", b.status); assertEquals(201, b.chapters); assertEquals(15, b.volumes)
        assertTrue(b.staff.any { it.name == "Chu-Gong" && it.role == "Story" })
        assertEquals("나 혼자만 레벨업", b.titles.native)
    }

    @Test fun d_merge_fillsGapsNeverReplaces() {
        val a = MediaDetails(Kind.MANGA, listOf("AniList"), aniListId = 1, score = 84, titles = MediaDetails.AltTitles(english = "Solo Leveling"))
        val b = MediaDetails(Kind.MANGA, listOf("MangaBaka"), score = 86, chapters = 201,
            titles = MediaDetails.AltTitles(native = "나 혼자만 레벨업", synonyms = listOf("나혼렙", "Solo Leveling")), staff = listOf(MediaDetails.Credit("Chu-Gong", "Story")))
        val m = MediaDetails.merge(a, b)
        assertEquals(84, m.score); assertEquals(201, m.chapters)
        assertEquals("나 혼자만 레벨업", m.titles.native)
        assertEquals("a synonym equal to a main title is dropped", listOf("나혼렙"), m.titles.synonyms)
        assertEquals(listOf("AniList", "MangaBaka"), m.sources)
        assertEquals(1, m.staff.size)
    }

    @Test fun e_pick_famousTitleBeatsRareSynonym() {
        val page = JSONObject(res("anilist_search_demon_slayer.json")).getJSONObject("Page").getJSONArray("media")
        val cands = (0 until page.length()).map { page.getJSONObject(it) }.map { o ->
            val t = o.getJSONObject("title")
            val mains = listOf("english", "romaji", "native").mapNotNull { k -> t.optString(k).takeIf { it.isNotBlank() && it != "null" } }
            val syn = o.getJSONArray("synonyms").let { a -> (0 until a.length()).map { a.getString(it) } }
            Candidate(o.getInt("id"), mains + syn, o.optJSONObject("startDate")?.optInt("year"), o.getInt("popularity"), mains.size)
        }
        // "Onigiri" (9k people) lists "Demon Slayer" as a synonym; the TV series (1M) is the one meant.
        assertEquals(101922, MediaDetailService.pick(cands, listOf("Demon Slayer"), null)?.id)
        assertEquals(112151, MediaDetailService.pick(cands, listOf("Demon Slayer: Kimetsu no Yaiba The Movie: Mugen Train"), 2020)?.id)
        assertNull("nothing close is never a match", MediaDetailService.pick(cands, listOf("Frieren"), null))
    }

    @Test fun f_service_savesAndWorksOffline() = runBlocking {
        val anime = JSONObject(res("anilist_solo_leveling_anime.json"))
        var calls = 0
        MediaDetailService.aniList = { _, v -> calls++; if (v.optInt("id") == 151807) JSONObject().put("Media", anime) else null }
        val req = MediaDetailService.Request(Kind.ANIME, "Solo Leveling", aniListId = 151807)
        val first = MediaDetailService.load(ctx, req)!!
        assertEquals(151807, first.aniListId)
        assertEquals(1, calls)
        // Offline, fresh process: the saved copy is shown at once (peek) and by load.
        MediaDetailService.clearMemory()
        MediaDetailService.aniList = { _, _ -> throw java.io.IOException("offline") }
        assertEquals(151807, MediaDetailService.peek(ctx, req)?.aniListId)
        assertEquals(first.characters, MediaDetailService.load(ctx, req)?.characters)
    }

    @Test fun g_manga_routesToMangaBakaWhenAniListMisses() = runBlocking {
        MediaDetailService.aniList = { q, _ -> if (q.contains("Page")) JSONObject().put("Page", JSONObject().put("media", org.json.JSONArray())) else null }
        MediaDetailService.httpGet = { url -> if (url.contains("mangabaka")) res("mangabaka_solo_leveling.json") else null }
        val d = MediaDetailService.load(ctx, MediaDetailService.Request(Kind.MANGA, "Solo Leveling"))!!
        assertTrue(d.sources.contains("MangaBaka"))
        assertEquals(201, d.chapters)
        // Novels pick MangaBaka's novel entry, not the manhwa.
        val n = MediaDetailService.load(ctx, MediaDetailService.Request(Kind.NOVEL, "Solo Leveling"))!!
        assertEquals(85266, n.mangaBakaId)
    }

    @Test fun h_hub_castAndCrewForLiveAction() {
        val body = """{"tmdb":1396,"title":"Breaking Bad","overview":"A teacher","genres":["Drama"],"keywords":["drug"],"rating":8.9,"votes":15000,
            "seasons":[{"n":1,"count":7},{"n":2,"count":13}],"companies":[{"name":"AMC","net":true}],
            "cast":[{"name":"Bryan Cranston","role":"Walter White","photo":"https://image.tmdb.org/t/p/w185/a.jpg"}],
            "crew":[{"name":"Vince Gilligan","job":"Creator"}]}"""
        val d = MediaDetails.fromHub(body, "tv")!!
        assertEquals(Kind.SERIES, d.kind); assertEquals(89, d.score); assertEquals(20, d.episodes)
        assertEquals("Walter White", d.cast.single().role); assertEquals("Creator", d.crew.single().role)
        assertEquals(listOf("AMC"), d.studios)
    }

    @Test fun i_labelsAndTabs() {
        assertEquals("468.8K", RichDetails.compact(468_792)); assertEquals("1.2M", RichDetails.compact(1_200_000)); assertEquals("999", RichDetails.compact(999))
        assertEquals("Light novel", MediaDetails.label("LIGHT_NOVEL"))
        assertEquals("#61 Most popular all time", RichDetails.rankingText(MediaDetails.Ranking(61, "POPULAR", true, "most popular all time", "TV")))
        assertEquals("#3 Highest rated 2023", RichDetails.rankingText(MediaDetails.Ranking(3, "RATED", false, "highest rated", "NOVEL", year = 2023)))
        assertEquals("Airing", RichDetails.statusText(MediaDetails(Kind.ANIME, status = "RELEASING")))
        assertEquals("Publishing", RichDetails.statusText(MediaDetails(Kind.MANGA, status = "RELEASING")))
        assertEquals(listOf(RichTab.CHAPTERS), RichTab.available(null))
        val d = MediaDetails.fromAniList(JSONObject(res("anilist_solo_leveling_manga.json")))!!
        assertTrue(RichTab.available(d).containsAll(listOf(RichTab.CHAPTERS, RichTab.OVERVIEW, RichTab.CHARACTERS, RichTab.RELATIONS, RichTab.SIMILAR)))
        // A ranking opens its own list: popular → POPULARITY_DESC, the season and year only when not all-time.
        val v = MediaDetailService.rankingVars(MediaDetails.Ranking(3, "RATED", false, "", "NOVEL", "SPRING", 2023), Kind.NOVEL, 1)
        assertEquals("SCORE_DESC", v.getJSONArray("sort").getString(0)); assertEquals(2023, v.getInt("year")); assertEquals("NOVEL", v.getJSONArray("f").getString(0))
        assertFalse(MediaDetailService.rankingVars(MediaDetails.Ranking(1, "POPULAR", true, "", "TV"), Kind.ANIME, 1).has("year"))
    }
}
