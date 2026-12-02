/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.online.telegram.td.TgAuth
import dev.asfakul.yumeiro.online.telegram.td.TgAuthState
import dev.asfakul.yumeiro.online.telegram.td.TgQr
import dev.asfakul.yumeiro.online.telegram.td.TgShelf
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.screens.sites.TgPlay
import dev.asfakul.yumeiro.ui.screens.sites.tileBadges
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r31 §11 (group I): the rebuilt Telegram page's own logic (QR sign-in, shelf, episodes, search, resume id). */
class GroupR31TelegramTest {
    private fun v(chat: Long, msg: Long, date: Long, name: String = "", caption: String = "", audio: Boolean = false, dur: Int = 0, h: Int = 0) =
        TgVideo(chat, msg, 1, name, "video/mp4", 0, dur, 0, h, date, caption, 0, audio)

    @Test fun a_qrState_fromTdlib() {
        val st = TgAuth.parse(buildJsonObject {
            put("@type", "authorizationStateWaitOtherDeviceConfirmation"); put("link", "tg://login?token=abc")
        })
        assertEquals(TgAuthState.WaitQr("tg://login?token=abc"), st)
    }

    @Test fun b_qrCode_onlyTelegramLinks_andScannableMatrix() {
        assertTrue(TgQr.isLoginLink("tg://login?token=AQID"))
        assertFalse(TgQr.isLoginLink("tg://login?token="))
        assertFalse(TgQr.isLoginLink("https://evil.example/login"))
        assertNull(TgQr.matrix("https://evil.example", 256))
        val m = TgQr.matrix("tg://login?token=AQIDBAUGBwgJCgsMDQ4PEA", 256)
        assertNotNull(m); m!!
        assertEquals(256, m.width); assertEquals(256, m.height)
        // A real QR code: dark and light modules both present, finder pattern in the top-left corner.
        var dark = 0
        for (y in 0 until m.height) for (x in 0 until m.width) if (m[x, y]) dark++
        assertTrue("dark=$dark", dark in 256 * 256 / 5..256 * 256 * 4 / 5)
        assertEquals(3, TgQr.steps().size)
    }

    @Test fun c_episodes_fromNamesAndCaptions() {
        assertEquals("S02E04", TgShelf.Episode.parse("Show.Name.S02E04.1080p.mkv")?.label)
        assertEquals("S01E12", TgShelf.Episode.parse("Show_S1_E12_720p")?.label)
        assertEquals("S03E07", TgShelf.Episode.parse("Show 3x07 [HD]")?.label)
        assertEquals("S02E05", TgShelf.Episode.parse("Season 2 Episode 5")?.label)
        assertEquals("EP 09", TgShelf.Episode.parse("Anime - EP 09 [Sub]")?.label)
        assertEquals("EP 123", TgShelf.Episode.parse("One Piece Episode 123")?.label)
        assertNull(TgShelf.Episode.parse("Movie (2024) 1080p x265"))
        assertNull(TgShelf.Episode.parse("1920x1080 sample"))
    }

    @Test fun d_search_wordByWord_anyOrder_accentsIgnored() {
        assertTrue(TgShelf.Match.matches("channel anime", "Anime channel 3"))
        assertTrue(TgShelf.Match.matches("pokemon", "Pokémon Horizons"))
        assertTrue(TgShelf.Match.matches("", "anything"))
        assertFalse(TgShelf.Match.matches("anime movie", "Anime channel"))
    }

    @Test fun e_favorites_toggleAndParse() {
        assertEquals(listOf(1L, 2L), TgShelf.Favorites.toggled(listOf(1L), 2L))
        assertEquals(listOf(1L), TgShelf.Favorites.toggled(listOf(1L, 2L), 2L))
        assertEquals(listOf(2L, 3L), TgShelf.Favorites.toggled(listOf(1L, 2L), 3L, max = 2))
        assertEquals(listOf(5L, -100123L), TgShelf.Favorites.parse("5, -100123,x,5"))
    }

    @Test fun f_watched_newestFirst_noDuplicates_capped() {
        val a = TgShelf.Entry(1, 10, "A"); val b = TgShelf.Entry(1, 11, "B")
        var list = TgShelf.Watched.recorded(emptyList(), a)
        list = TgShelf.Watched.recorded(list, b)
        list = TgShelf.Watched.recorded(list, a.copy(at = 5))
        assertEquals(listOf("tg:1:10", "tg:1:11"), list.map { it.id })
        val many = (1..60).fold(emptyList<TgShelf.Entry>()) { l, i -> TgShelf.Watched.recorded(l, TgShelf.Entry(2, i.toLong(), "x")) }
        assertEquals(TgShelf.Watched.MAX, many.size)
        assertEquals("tg:2:60", many.first().id)
    }

    @Test fun g_newestFromStarred_mergedByDate_videosOnly() {
        val out = TgShelf.newest(listOf(listOf(v(1, 1, 100), v(1, 2, 300)), listOf(v(2, 1, 200), v(2, 2, 400, audio = true))), max = 24)
        assertEquals(listOf(300L, 200L, 100L), out.map { it.date })
        assertEquals(2, TgShelf.newest(listOf((1..10).map { v(1, it.toLong(), it.toLong()) }), max = 2).size)
    }

    @Test fun h_stableResumeId_titleAndProgress() {
        assertEquals("tg:-1001:42", TgShelf.playId(-1001, 42))
        assertEquals("Ep 1 is here", TgPlay.title(v(1, 1, 0, name = "file.mkv", caption = "Ep 1 is here\nmore"), "Chat"))
        assertEquals("My Show S01E02", TgPlay.title(v(1, 1, 0, name = "My_Show_S01E02.mkv"), "Chat"))
        assertEquals(0.5f, TgPlay.progress(30_000, 60), 0.001f)
        assertEquals(0f, TgPlay.progress(0, 60), 0f)
        assertEquals(1f, TgPlay.progress(90_000, 60), 0f)
        assertEquals("12:04 · 720p", tileBadges(v(1, 1, 0, dur = 724, h = 720)))
    }
}
