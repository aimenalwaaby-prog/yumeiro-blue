/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import dev.asfakul.yumeiro.intel.MediaCategory
import dev.asfakul.yumeiro.online.meta.TitleRelations
import dev.asfakul.yumeiro.ui.screens.online.DetailTab
import dev.asfakul.yumeiro.ui.screens.online.EpisodeWindow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r31 §9 (group G): the title page tabs, the episode window and the Relations list. */
@RunWith(RobolectricTestRunner::class)
class GroupR31DetailsTest {
    @Test fun a_tabs_inOwnerOrder_emptyOnesLeftOut() {
        val all = DetailTab.available(episodes = true, details = true, relations = true, cast = true, production = true, trailer = true)
        assertEquals(listOf("episodes", "details", "relations", "cast", "production", "trailer"), all.map { it.id })
        val some = DetailTab.available(episodes = false, details = true, relations = false, cast = true, production = false, trailer = true)
        assertEquals(listOf(DetailTab.DETAILS, DetailTab.CAST, DetailTab.TRAILER), some)
        assertTrue(DetailTab.available(false, false, false, false, false, false).isEmpty())
    }

    @Test fun b_tabPick_keptWhenThere_elseFirst() {
        val tabs = listOf(DetailTab.EPISODES, DetailTab.CAST)
        assertEquals(DetailTab.EPISODES, DetailTab.pick(null, tabs))
        assertEquals(DetailTab.CAST, DetailTab.pick("cast", tabs))
        assertEquals(DetailTab.EPISODES, DetailTab.pick("relations", tabs))
        assertNull(DetailTab.pick("cast", emptyList()))
    }

    @Test fun c_episodeWindow_fiveThenTenMore() {
        assertEquals(5, EpisodeWindow.FIRST)
        assertEquals(5, EpisodeWindow.shown(EpisodeWindow.FIRST, 24))
        assertEquals(3, EpisodeWindow.shown(EpisodeWindow.FIRST, 3))
        assertEquals(15, EpisodeWindow.more(5, 24))
        assertEquals(24, EpisodeWindow.more(15, 24))
        assertTrue(EpisodeWindow.hasMore(5, 24))
        assertFalse(EpisodeWindow.hasMore(24, 24))
        assertFalse(EpisodeWindow.hasMore(5, 3))
    }

    private fun edge(type: String, id: Int, nodeType: String, format: String, en: String?, ro: String, adult: Boolean = false, year: Int = 2020) =
        """{"relationType":"$type","node":{"id":$id,"idMal":${id + 1000},"type":"$nodeType","format":"$format","isAdult":$adult,
           "title":{"english":${en?.let { "\"$it\"" } ?: "null"},"romaji":"$ro"},"seasonYear":$year,"coverImage":{"large":"https://img/$id.jpg"}}}"""

    @Test fun d_relations_storyOrder_categories_adultAndMusicDropped() {
        val data = JSONObject("""{"Media":{"relations":{"edges":[
            ${edge("ADAPTATION", 1, "MANGA", "MANGA", "The Manga", "Manga R")},
            ${edge("SEQUEL", 2, "ANIME", "TV", null, "Zoku")},
            ${edge("SOURCE", 3, "MANGA", "NOVEL", "Light Novel", "LN")},
            ${edge("PREQUEL", 4, "ANIME", "MOVIE", "Zero", "Zero R")},
            ${edge("OTHER", 5, "ANIME", "MUSIC", "Opening", "Op")},
            ${edge("SIDE_STORY", 6, "ANIME", "OVA", "Adult side", "A", adult = true)},
            ${edge("SEQUEL", 2, "ANIME", "TV", null, "Zoku")}
        ]}}}""")
        val r = TitleRelations.parse(data)
        assertEquals(listOf("PREQUEL", "SEQUEL", "SOURCE", "ADAPTATION"), r.map { it.kind })
        assertEquals(listOf("Zero", "Zoku", "Light Novel", "The Manga"), r.map { it.rec.title })
        assertEquals(listOf(MediaCategory.ANIME, MediaCategory.ANIME, MediaCategory.NOVEL, MediaCategory.MANGA), r.map { it.rec.category })
        assertEquals("al:4", r[0].rec.key)
        assertEquals(4, r[0].rec.ids.anilist)
        assertEquals(1004, r[0].rec.ids.mal)
        assertEquals("https://img/4.jpg", r[0].rec.cover)
        assertTrue(TitleRelations.parse(JSONObject("{}")).isEmpty())
    }
}
