/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.online.upcoming.TvmazeSchedule
import dev.asfakul.yumeiro.online.upcoming.Upcoming
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery.Audio
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery.Query
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery.Sort
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery.Status
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery.Type
import dev.asfakul.yumeiro.online.upcoming.UpcomingQuery.Window
import dev.asfakul.yumeiro.online.upcoming.UpcomingSources
import dev.asfakul.yumeiro.sources.hub.HubDiscover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * R28 item 48: the Upcoming filter rebuild. Industries (Bollywood, Tollywood, Kollywood, Sandalwood…), languages,
 * web series by country, several genres, status, sub / dub and "on my sources" from your own sources, platform,
 * window and sort. Pure parts; the page itself is checked on phone and TV by GroupR28UpcomingDeviceTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR28UpcomingTest {
    private val today = LocalDate.of(2026, 12, 1)
    private fun e(t: String, day: Long, rank: Int = 0, genres: List<String> = emptyList(), country: String? = null, lang: String? = null,
                  network: String? = null, ep: Int? = 3) =
        Upcoming.Entry(t, today.plusDays(day), rank, null, 1, ep, null, t.hashCode().toLong(), country = country, genres = genres, lang = lang, network = network)

    @Test fun indianIndustriesAreCountryPlusLanguage() {
        val ids = UpcomingQuery.INDUSTRIES.associateBy { it.id }
        assertEquals("IN" to "hi", ids.getValue("bollywood").let { it.origin to it.lang })
        assertEquals("IN" to "te", ids.getValue("tollywood").let { it.origin to it.lang })
        assertEquals("IN" to "ta", ids.getValue("kollywood").let { it.origin to it.lang })
        assertEquals("IN" to "kn", ids.getValue("sandalwood").let { it.origin to it.lang })
        assertEquals("IN" to "ml", ids.getValue("mollywood").let { it.origin to it.lang })
        assertEquals("BD" to "bn", ids.getValue("dhallywood").let { it.origin to it.lang })
        assertTrue("many industries", UpcomingQuery.INDUSTRIES.size >= 30)
        assertEquals("ids are unique", UpcomingQuery.INDUSTRIES.size, ids.size)
    }

    @Test fun industryAsksTheServerForThatOriginAndLanguage() {
        val q = Query(type = Type.MOVIES, industry = "sandalwood", genres = setOf("Action"))
        assertTrue(UpcomingQuery.wantsQuery(q))
        val h = UpcomingQuery.hubQuery(q)!!
        val path = HubDiscover.path(h, 1)
        assertTrue(path, path.contains("type=movie") && path.contains("sort=upcoming") && path.contains("origin=IN") && path.contains("lang=kn"))
        assertTrue("Action is TMDB film genre 28: $path", path.contains("genre=28"))
        // Same filters, other page → same cache key; another industry → another key.
        assertEquals(UpcomingQuery.hubKey(h), UpcomingQuery.hubKey(h.copy()))
        assertFalse(UpcomingQuery.hubKey(h) == UpcomingQuery.hubKey(UpcomingQuery.hubQuery(q.copy(industry = "tollywood"))!!))
        // A plain worldwide list is not a hub query; web series never are (TVmaze web schedules).
        assertNull(UpcomingQuery.hubQuery(Query()))
        assertNull(UpcomingQuery.hubQuery(Query(type = Type.WEB, country = "IN", lang = "hi")))
        // A theme without a series genre id goes as a keyword.
        val anime = UpcomingQuery.hubQuery(Query(type = Type.ANIME, country = "JP", genres = setOf("Isekai")))!!
        assertTrue(anime.anime && anime.genres.isEmpty() && anime.keywords.isNotEmpty())
    }

    @Test fun webSeriesByCountryUseTvmazeWebSchedules() {
        assertEquals("WEB_IN", TvmazeSchedule.webKey("IN"))
        assertEquals(TvmazeSchedule.STREAMING, TvmazeSchedule.webKey(null))
        assertEquals(TvmazeSchedule.STREAMING, TvmazeSchedule.webKey(TvmazeSchedule.STREAMING))
        assertEquals("https://api.tvmaze.com/schedule/web?country=IN&date=$today", TvmazeSchedule.url("WEB_IN", today))
        assertEquals("https://api.tvmaze.com/schedule/web?country=&date=$today", TvmazeSchedule.url("WEB", today))
        assertEquals("https://api.tvmaze.com/schedule?country=IN&date=$today", TvmazeSchedule.url("IN", today))
        assertEquals("WEB_IN", UpcomingQuery.scheduleSource(Query(type = Type.WEB, country = "IN")))
    }

    @Test fun tvmazeEntriesCarryLanguageChannelAndWeb() {
        val body = """[{"airdate":"$today","airtime":"","season":1,"number":1,
            "_embedded":{"show":{"id":7,"name":"Paatal Lok","language":"Hindi","genres":["Crime"],"weight":90,
            "network":null,"webChannel":{"name":"Prime Video","country":{"code":"IN"}}}}}]"""
        val list = TvmazeSchedule.parseDay(body, ZoneId.of("Asia/Kolkata"))
        assertEquals(1, list.size)
        val x = list[0]
        assertEquals("hi", x.lang); assertEquals("Prime Video", x.network); assertTrue(x.web); assertEquals("IN", x.country)
        // Saved and read back with the new fields.
        val back = Upcoming.decodeCache(Upcoming.encodeCache(list).byteInputStream())
        assertEquals(listOf(x.copy(audio = emptySet(), onSources = 0)), back)
    }

    @Test fun languageCodesAndNames() {
        assertEquals("te", UpcomingQuery.langCode("Telugu"))
        assertEquals("kn", UpcomingQuery.langCode("Kannada"))
        assertEquals("zh", UpcomingQuery.langCode("Mandarin"))
        assertEquals("ko", UpcomingQuery.langCode("ko"))
        assertNull(UpcomingQuery.langCode(""))
        assertEquals("Telugu", UpcomingQuery.languageName("te", java.util.Locale.ENGLISH))
        assertTrue(UpcomingQuery.languages(emptyList(), "", java.util.Locale.ENGLISH).containsAll(listOf("hi", "te", "ta", "kn", "ml", "bn")))
        assertEquals("search reaches every ISO language", "sw", UpcomingQuery.languages(emptyList(), "swahili", java.util.Locale.ENGLISH).first())
    }

    @Test fun everyFilterRunsOnTheList() {
        val list = listOf(
            e("Pushpa 3", 2, rank = 1, genres = listOf("Action", "Drama"), country = "IN", lang = "te", ep = null),
            e("Kantara 2", 5, rank = 2, genres = listOf("Action"), country = "IN", lang = "kn", ep = null),
            e("Mirzapur", 1, rank = 3, genres = listOf("Crime", "Drama"), country = "IN", lang = "hi", network = "Prime Video", ep = 4),
            e("Late Film", 80, rank = 4, genres = listOf("Drama"), country = "US", lang = "en", ep = null),
        )
        fun names(q: Query) = UpcomingQuery.apply(list, q, today).map { it.title }
        assertEquals(listOf("Mirzapur", "Pushpa 3", "Kantara 2"), names(Query()))
        assertEquals(listOf("Mirzapur", "Pushpa 3", "Kantara 2", "Late Film"), names(Query(window = Window.THREE_MONTHS)))
        assertEquals(listOf("Pushpa 3"), names(Query(industry = "tollywood")))
        assertEquals(listOf("Kantara 2"), names(Query(lang = "kn")))
        assertEquals("all genres must match", listOf("Mirzapur", "Pushpa 3"), names(Query(genres = setOf("drama"))))
        assertEquals(listOf("Pushpa 3"), names(Query(genres = setOf("Drama", "Action"))))
        assertEquals(listOf("Mirzapur"), names(Query(network = "prime video")))
        assertEquals(listOf("Mirzapur"), names(Query(status = Status.EPISODES)))
        assertEquals(listOf("Pushpa 3", "Kantara 2"), names(Query(status = Status.PREMIERES)))
        assertEquals(listOf("Kantara 2", "Mirzapur", "Pushpa 3"), names(Query(sort = Sort.TITLE)))
        assertEquals(listOf("Pushpa 3", "Kantara 2", "Mirzapur"), names(Query(sort = Sort.POPULAR)))
        assertEquals("nothing is dubbed yet", emptyList<String>(), names(Query(audio = Audio.DUB)))
        assertEquals(2, UpcomingQuery.activeCount(Query(industry = "tollywood", audio = Audio.DUB)))
    }

    @Test fun yourSourcesSaySubDubAndComingSoon() {
        fun item(n: String, dub: Set<String> = emptySet()) = OnlineItem(n, "https://x/$n", "Ext", null, dub = dub)
        val pages = listOf(
            "AnimeExt" to listOf(
                OnlineRow("AnimeExt", "Popular", listOf(item("Frieren Season 2 (Dub)"), item("Dandadan", setOf("Subbed")))),
                OnlineRow("AnimeExt", "Upcoming anime", listOf(item("Chainsaw Man: Reze Arc"))),
            ),
            "HindiExt" to listOf(OnlineRow("HindiExt", "Latest", listOf(item("Frieren [Hindi Dub]"), item("Mirzapur S04")))),
            "Other" to listOf(OnlineRow("Other", "Coming Soon", listOf(item("Chainsaw Man: Reze Arc")))),
        )
        val idx = UpcomingSources.index(pages)
        assertEquals(3, idx.pages)
        assertEquals("one coming-soon title, not twice", listOf("Chainsaw Man: Reze Arc"), idx.soon.map { it.name })
        assertTrue(UpcomingSources.isSoonRow("Coming soon") && UpcomingSources.isSoonRow("Airing schedule") && !UpcomingSources.isSoonRow("Popular"))
        val cal = listOf(e("Frieren", 1), e("Dandadan", 2), e("Mirzapur", 3), e("Unknown Show", 4))
        val marked = UpcomingSources.annotate(cal, idx).associateBy { it.title }
        assertEquals(2, marked.getValue("Frieren").onSources)
        assertEquals(setOf("DUB"), marked.getValue("Frieren").audio)
        assertEquals(setOf("SUB"), marked.getValue("Dandadan").audio)
        assertEquals(1, marked.getValue("Mirzapur").onSources)
        assertEquals(0, marked.getValue("Unknown Show").onSources)
        val names = UpcomingQuery.apply(marked.values.toList(), Query(audio = Audio.DUB), today).map { it.title }
        assertEquals(listOf("Frieren"), names)
        assertEquals(listOf("Frieren", "Dandadan", "Mirzapur"), UpcomingQuery.apply(marked.values.toList(), Query(onSources = true), today).map { it.title })
    }

    @Test fun optionsGrowWithTheServer() {
        val list = listOf(e("A", 1, genres = listOf("Drama"), lang = "te", network = "Aha"), e("B", 2, genres = listOf("Comedy"), lang = "te", network = "Zee5"))
        val local = UpcomingQuery.options(list, Type.SERIES, hubOn = false)
        assertEquals(listOf("Comedy", "Drama"), local.genres)
        assertEquals(listOf("te"), local.languages)
        assertEquals(listOf("Aha", "Zee5"), local.networks)
        val hub = UpcomingQuery.options(list, Type.SERIES, hubOn = true)
        assertTrue("catalog genres when the server filters: ${hub.genres.size}", hub.genres.size > 15 && hub.genres.take(2) == listOf("Comedy", "Drama"))
    }

    @Test fun savedPerProfileRoundTrip() {
        val q = Query(type = Type.WEB, country = "IN", industry = "kollywood", lang = "ta", genres = setOf("Drama", "Thriller"),
            status = Status.PREMIERES, audio = Audio.DUB, network = "Hotstar", provider = 122, providerName = "Hotstar",
            onSources = true, window = Window.THREE_MONTHS, sort = Sort.POPULAR)
        assertEquals(q, UpcomingQuery.decode(UpcomingQuery.encode(q)))
        assertNull(UpcomingQuery.decode("not json"))
        assertEquals(Query(), UpcomingQuery.decode("{}"))
    }
}
