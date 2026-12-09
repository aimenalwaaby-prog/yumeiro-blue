/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r42

import dev.asfakul.yumeiro.meta.ArtSize
import dev.asfakul.yumeiro.meta.MediaDetails
import dev.asfakul.yumeiro.online.telegram.TgTitle
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.screens.sites.TgFacts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r42 (owner: the Telegram banner is not clear; show all the details): title reading, picture sizes, facts. */
class R42TelegramArtTest {
    private fun g(s: String) = TgTitle.read(s)

    @Test fun a_filmFileNames() {
        g("Dune.Part.Two.2024.2160p.WEB-DL.DDP5.1.Atmos.mkv")!!.let { assertEquals("Dune Part Two", it.title); assertEquals(2024, it.year); assertTrue(!it.series) }
        g("Oppenheimer (2023) 1080p BluRay x265 Hindi ESub.mp4")!!.let { assertEquals("Oppenheimer", it.title); assertEquals(2023, it.year) }
        g("Blade.Runner.2049.2017.1080p.mkv")!!.let { assertEquals("Blade Runner 2049", it.title); assertEquals(2017, it.year) }
        g("1917 (2019) 720p")!!.let { assertEquals("1917", it.title); assertEquals(2019, it.year) }
        g("Charlotte's Web 2006 720p")!!.let { assertEquals("Charlotte's Web", it.title) }
    }

    @Test fun b_seriesAndAnime() {
        g("The.Bear.S03E04.720p.HEVC.mkv")!!.let { assertEquals("The Bear", it.title); assertEquals(3, it.season); assertEquals(4, it.episode) }
        g("[SubsPlease] Frieren - 12 (1080p) [ABCD1234].mkv")!!.let { assertEquals("Frieren", it.title); assertEquals(12, it.episode); assertTrue(it.series) }
        g("Breaking Bad Season 2 Episode 5")!!.let { assertEquals("Breaking Bad", it.title); assertEquals(2, it.season); assertEquals(5, it.episode) }
        g("Dark 1x03 Bangla")!!.let { assertEquals("Dark", it.title); assertEquals(1, it.season); assertEquals(3, it.episode) }
    }

    @Test fun c_captionsAndJunk() {
        g("🎬 Inception (2010) @MoviesHub #SciFi")!!.let { assertEquals("Inception", it.title); assertEquals(2010, it.year) }
        assertNull(g("video.mp4"))
        assertNull(g("@channel 1080p"))
        // The caption wins unless only the file name says year or episode.
        assertEquals("Interstellar", TgTitle.guess("Interstellar.2014.1080p.mkv", "Best movie ever!!")!!.title)
        assertEquals("Arrival", TgTitle.guess("vid_123.mp4", "Arrival (2016)\nLanguage: English")!!.title)
    }

    private fun video(name: String, sec: Int, caption: String = "", w: Int = 1920, h: Int = 1080) =
        TgVideo(1, 2, 3, name, "video/mp4", 1_400_000_000, sec, w, h, 1_700_000_000, caption, 4)

    @Test fun d_requestOnlyForLongVideos() {
        assertEquals(MediaDetails.Kind.MOVIE, TgTitle.request(video("Dune.2021.1080p.mkv", 9_300))!!.kind)
        assertNull("a short clip is not a film", TgTitle.request(video("Dune.2021.1080p.mkv", 120)))
        assertEquals(MediaDetails.Kind.SERIES, TgTitle.request(video("The.Bear.S01E01.mkv", 1_800))!!.kind)
        assertNull("music asks nothing", TgTitle.request(video("Dune.2021.mkv", 9_300).copy(audio = true)))
    }

    @Test fun e_artSizes() {
        val b = "https://image.tmdb.org/t/p/w780/abc.jpg"
        assertEquals("https://image.tmdb.org/t/p/w1280/abc.jpg", ArtSize.backdrop(b, 1000))
        assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", ArtSize.backdrop(b, 2400))
        assertEquals("never below the size named", b, ArtSize.backdrop(b, 300))
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", ArtSize.poster("https://image.tmdb.org/t/p/w185/p.jpg", 300))
        assertEquals("other hosts are kept", "https://s4.anilist.co/b.jpg", ArtSize.backdrop("https://s4.anilist.co/b.jpg", 2000))
        assertEquals("https://image.tmdb.org/t/p/w300/abc.jpg", ArtSize.preview(b, poster = false))
        assertNull(ArtSize.backdrop(null, 100))
    }

    @Test fun f_hubAnswerKeepsPictures() {
        val d = MediaDetails.fromHub("""{"tmdb":7,"title":"Dune","year":2021,"poster":"https://image.tmdb.org/t/p/w500/p.jpg","backdrop":"https://image.tmdb.org/t/p/w780/b.jpg","genres":["Science Fiction","Adventure"]}""", "movie")!!
        assertEquals("https://image.tmdb.org/t/p/w780/b.jpg", d.backdrop)
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", d.poster)
        assertEquals(1, d.artV)
        val plain = MediaDetails.fromHub("""{"tmdb":7,"backdrop":"http://x/b.jpg"}""", "movie")!!
        assertNull("https only", plain.backdrop)
        val merged = MediaDetails.merge(plain, d)
        assertEquals(d.backdrop, merged.backdrop)
    }

    @Test fun g_telegramCoverAndPreview() {
        val m = Json.parseToJsonElement("""{"@type":"message","id":9,"chat_id":5,"date":1700000000,"content":{"@type":"messageVideo",
            "caption":{"text":"Dune (2021)"},
            "cover":{"@type":"photo","sizes":[{"type":"m","width":320,"height":180,"photo":{"id":71}},{"type":"y","width":1280,"height":720,"photo":{"id":72}}]},
            "video":{"file_name":"dune.mkv","mime_type":"video/x-matroska","duration":9300,"width":1920,"height":1080,
              "minithumbnail":{"width":40,"height":22,"data":"AAEC"},"thumbnail":{"width":320,"height":180,"file":{"id":70}},"video":{"id":69,"size":10}}}}""").jsonObject
        val v = TgLibrary.parseVideo(m)!!
        assertEquals(72, v.coverFileId)
        assertEquals("AAEC", v.mini)
        assertEquals(70, v.thumbFileId)
        assertEquals(0, TgLibrary.largestPhoto(null))
    }

    @Test fun h_factsLine() {
        val d = MediaDetails(kind = MediaDetails.Kind.MOVIE, startYear = 2024, genres = listOf("Science Fiction", "Adventure", "Drama"), score = 78,
            titles = MediaDetails.AltTitles(english = "Dune: Part Two"))
        val v = video("Dune.Part.Two.2024.2160p.mkv", 9_960, w = 3840, h = 1606)
        assertEquals("Film · 2024 · Science Fiction, Adventure · 2h 46m · 4K", TgFacts.line("Film", d, TgTitle.guess(v.name, ""), v))
        assertEquals("7.8", TgFacts.score(d))
        assertEquals("Dune: Part Two", TgFacts.title(d, null, "x"))
        assertEquals("The Bear · S3 E4", TgFacts.title(d.copy(titles = MediaDetails.AltTitles(english = "The Bear")), g("The.Bear.S03E04"), "x"))
        val nothing = video("clip.mp4", 75, w = 1280, h = 720)
        assertEquals("Video · 1m · 720p", TgFacts.line("Video", null, null, nothing))
        assertNotNull(TgFacts.size(1_400_000_000))
    }
}
