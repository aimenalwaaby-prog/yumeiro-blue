/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.tracking.AnimePlanetExport
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

/** r44 N11 (issue #83): the Anime-Planet export is a valid MyAnimeList XML list, anime and manga apart. */
class GroupR44AnimePlanetTest {
    private val links = listOf(
        MalTrack.Link("v:a|1", 5114, false, "Fullmetal Alchemist: Brotherhood", MalTrack.Status.COMPLETED, 10, 1, progress = 64),
        MalTrack.Link("v:a|2", 21, false, "One Piece & <Friends> ]]> test", null, progress = 3),
        MalTrack.Link("v:a|3", 1535, false, "Death Note", null),
        MalTrack.Link("m:b|1", 2, true, "Berserk", MalTrack.Status.WATCHING, 9, progress = 120),
    )

    private fun parse(x: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(x.byteInputStream())

    @Test fun animeFile() {
        val anime = AnimePlanetExport.linksFor(links, manga = false)
        assertEquals(3, anime.size)
        val d = parse(AnimePlanetExport.xml(anime, manga = false))
        assertEquals("1", d.getElementsByTagName("user_export_type").item(0).textContent)
        val items = d.getElementsByTagName("anime")
        assertEquals(3, items.length)
        val text = (0 until items.length).map { items.item(it).textContent }
        val fma = text.first { "5114" in it }
        assertTrue("Completed" in fma && "64" in fma)
        val op = text.first { "One Piece" in it }
        assertTrue("watched-something without a status is Watching", "Watching" in op)
        assertTrue("]]> survives in the title", "]]> test" in op)
        assertTrue("nothing watched, no status: Plan to Watch", "Plan to Watch" in text.first { "1535" in it })
    }

    @Test fun mangaFile() {
        val manga = AnimePlanetExport.linksFor(links, manga = true)
        val d = parse(AnimePlanetExport.xml(manga, manga = true))
        assertEquals("2", d.getElementsByTagName("user_export_type").item(0).textContent)
        assertEquals("120", d.getElementsByTagName("my_read_chapters").item(0).textContent)
        assertEquals("Reading", d.getElementsByTagName("my_status").item(0).textContent)
        assertFalse(AnimePlanetExport.xml(manga, true).contains("<anime>"))
    }

    @Test fun progressIsStored() {
        val back = MalTrack.decode(MalTrack.encode(links))
        assertEquals(64, back.getValue("v:a|1").progress)
        assertEquals(120, back.getValue("m:b|1").progress)
    }
}
