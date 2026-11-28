/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R28 item 6: what the finder is asked for when a Telegram post, a link or a file is playing. */
class R28SubtitleSubjectTest {
    private fun p(s: String) = SubtitleTranslate.parseVideoTitle(s)

    @Test fun fileNames() {
        p("Solo.Leveling.S01E03.1080p.WEB-DL.x264.mkv").let { assertEquals("Solo Leveling", it.name); assertEquals(1, it.season); assertEquals(3, it.episode) }
        p("The.Little.Shop.of.Horrors.1960.720p.mp4").let { assertEquals("The Little Shop of Horrors", it.name); assertEquals(1960, it.year); assertNull(it.episode) }
        p("Demon_Slayer_2x05_[SubsPlease].mkv").let { assertEquals("Demon Slayer", it.name); assertEquals(2, it.season); assertEquals(5, it.episode) }
    }

    @Test fun telegramCaptions() {
        p("🎬 Demon Slayer — Episode 5 [1080p] #anime @AnimeChannel\nJoin us for more").let {
            assertEquals("Demon Slayer", it.name); assertNull(it.season); assertEquals(5, it.episode)
        }
        p("🔥 Solo Leveling S01E12 English Dub #SoloLeveling").let { assertEquals("Solo Leveling", it.name); assertEquals(12, it.episode) }
        p("@channel · 1234").let { assertTrue(it.name.isNotBlank()) }
    }

    @Test fun subjectIsPerVideoAndDeliversToThePlayer() {
        val got = ArrayList<OnlineSubtitle>()
        val a = SubtitleTranslate.subjectForVideo("tg:1", "Solo Leveling S01E03", emptyList(), { got += it }, { true })
        val b = SubtitleTranslate.subjectForVideo("tg:2", "Solo Leveling S01E04", emptyList(), { got += it }, { true })
        assertNotEquals(a.key, b.key)
        assertEquals("Solo Leveling", a.title); assertEquals(1, a.season); assertEquals(3, a.episode)
        a.deliver(OnlineSubtitle("Bangla (translated)", "file:///x.vtt", emptyMap(), auto = true))
        assertEquals(1, got.size)
    }

    @Test fun loadedEnglishFileIsTheSource() {
        val en = OnlineSubtitle("English", "content://picked/sub.srt", emptyMap())
        assertEquals(en, SubtitleTranslate.englishTrack(listOf(OnlineSubtitle("Bangla", "content://b", emptyMap()), en)))
    }
}
