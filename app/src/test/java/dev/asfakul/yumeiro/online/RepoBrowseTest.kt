/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import org.junit.Assert.assertEquals
import org.junit.Test

class RepoBrowseTest {
    private val repos = listOf(
        RepoBrowse.Row("https://a/repo.json", "Anime Hub", "CloudStream", "curated", github = "someone/anime-hub"),
        RepoBrowse.Row("https://b/manifest.json", "Movie Pack", "Vega", "user", description = "Hindi movies"),
        RepoBrowse.Row("https://c/repo.json", "Sky Mega", "SkyStream", "user"),
        RepoBrowse.Row("https://d/repo.json", "Drama Box", "CloudStream", "community"),
    )

    @Test fun searchMatchesEveryWordAcrossFields() {
        assertEquals(listOf("Anime Hub"), RepoBrowse.repos(repos, "anime someone").map { it.name })
        assertEquals(listOf("Movie Pack"), RepoBrowse.repos(repos, "HINDI").map { it.name })
        assertEquals(4, RepoBrowse.repos(repos, "  ").size)
        assertEquals(emptyList<String>(), RepoBrowse.repos(repos, "anime vega").map { it.name })
    }

    @Test fun typeAndOriginFilters() {
        assertEquals(listOf("Anime Hub", "Drama Box"), RepoBrowse.repos(repos, type = "cloudstream").map { it.name })
        assertEquals(listOf("Drama Box"), RepoBrowse.repos(repos, type = "CloudStream", origin = "community").map { it.name })
        assertEquals(listOf("Sky Mega"), RepoBrowse.repos(repos, "sky", type = "SkyStream").map { it.name })
        assertEquals(listOf("CloudStream", "Vega", "SkyStream"), RepoBrowse.types(repos.map { it.type }))
    }

    @Test fun providersFilterByTypeAndCategory() {
        val p = listOf(
            RepoBrowse.Provider("1", "HiAnime", "Vega", listOf("Anime"), "Movie Pack"),
            RepoBrowse.Provider("2", "VegaMovies", "Vega", listOf("Movies", "Series"), "Movie Pack", "hi"),
            RepoBrowse.Provider("3", "SkyDrama", "SkyStream", listOf("Drama"), "Sky Mega"),
        )
        assertEquals(listOf("VegaMovies"), RepoBrowse.providers(p, category = "series").map { it.name })
        assertEquals(listOf("SkyDrama"), RepoBrowse.providers(p, type = "SkyStream").map { it.name })
        assertEquals(listOf("VegaMovies"), RepoBrowse.providers(p, "hi movies").map { it.name })
    }

    @Test fun categoryWords() {
        assertEquals("Series", RepoBrowse.categoryOf("TvSeries"))
        assertEquals("Anime", RepoBrowse.categoryOf("anime"))
        assertEquals("Movies", RepoBrowse.categoryOf("movie"))
        assertEquals("Drama", RepoBrowse.categoryOf("AsianDrama"))
        assertEquals("Other", RepoBrowse.categoryOf("x"))
    }
}
