/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainPageRequest
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.StreamRequest
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.UniversalAdd
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.stremio.StremioStreams
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r36 A5 (#74 "Stremio and Vega addons, check it please"): the real public add-ons, added the way a user adds
 * them (Add anything with the link), on the device's network. No fixtures. Everything added is removed again.
 *  a Stremio: Cinemeta (catalog + meta), Anime Kitsu (catalog + search), OpenSubtitles v3 (subtitles only) and
 *    Torrentio (streams only: torrents come back as magnet links for TorrServer, never as a crash or nothing).
 *  b Vega: the Vega providers repository (Zenda-Cross/vega-providers manifest.json): listed, the first enabled
 *    providers installed, home rows, search and a title page tried on each; at least one must answer
 *    (they are live sites, one being down is normal). Results are logged for the docs.
 */
@RunWith(AndroidJUnit4::class)
class GroupR36RealAddonsDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R36ADDONS", s)

    @Test fun a_realStremioAddons() {
        val links = listOf(
            "https://v3-cinemeta.strem.io/manifest.json",
            "https://anime-kitsu.strem.fun/manifest.json",
            "https://opensubtitles-v3.strem.io/manifest.json",
            "https://torrentio.strem.fun/manifest.json",
        )
        try {
            for (l in links) {
                val r = runBlocking { UniversalAdd.add(ctx, l) }.getOrThrow()
                log("STREMIO add $l kind=${r.kind} msg='${r.message}'")
                assertEquals(l, UniversalAdd.Kind.STREMIO, r.kind)
            }
            val names = StremioAddons.addons.value.map { it.name }
            log("STREMIO addons=$names")
            assertTrue("all four kept: $names", StremioAddons.addons.value.size >= 4)

            val cinemeta = SourceHub.providers().firstOrNull { it.name.startsWith("Cinemeta") }
            assertTrue("Cinemeta is a video source · ${SourceHub.providers().map { it.name }}", cinemeta != null)
            val row = cinemeta!!.mainPage.first()
            val home = runBlocking { cinemeta.getMainPage(1, MainPageRequest(row.name, row.data, false)) }
            val items = home?.items?.flatMap { it.list }.orEmpty()
            log("STREMIO cinemeta row='${row.name}' items=${items.take(5).map { it.name }}")
            assertTrue("Cinemeta home row has titles", items.isNotEmpty())
            val page = runBlocking { cinemeta.load(items.first().url) }
            log("STREMIO cinemeta load=${page?.name} type=${page?.type}")
            assertTrue("Cinemeta title page", page != null && page.name.isNotBlank())

            val kitsu = SourceHub.providers().firstOrNull { it.name.startsWith("Anime Kitsu") }
            assertTrue("Anime Kitsu is a video source", kitsu != null)
            val hits = runBlocking { kitsu!!.search("naruto") }.orEmpty()
            log("STREMIO kitsu search=${hits.take(5).map { it.name }}")
            assertTrue("Anime Kitsu search finds Naruto", hits.any { it.name.contains("Naruto", true) })

            val subs = StremioAddons.addons.value.first { it.name.startsWith("OpenSubtitles") }
            assertTrue("OpenSubtitles answers subtitles for movies", subs.supports("subtitles", "movie", "tt0111161"))
            val subJson = runBlocking { StremioAddons.getJson(ctx, "${subs.base}/subtitles/movie/tt0111161.json") }
            log("STREMIO opensubtitles ${subJson.toString().take(200)}")
            assertTrue("subtitles answer", subJson.toString().contains("subtitles"))

            // Torrentio is stream-only: asked for every title with an IMDb id; its torrents become magnet links.
            assertTrue("Torrentio counted as a stream add-on", StremioStreams.streamOnly(StremioAddons.addons.value).any { it.name.startsWith("Torrentio") })
            val events = runBlocking {
                withTimeoutOrNull(40_000) {
                    StremioStreams.streams(ctx, StreamRequest(null, "tt0111161", "movie", null, null, "The Shawshank Redemption", 1994)).toList()
                }
            }.orEmpty()
            val magnets = events.filterIsInstance<LinkEvent.Skipped>().count { it.toString().contains("magnet:") }
            log("STREMIO torrentio events=${events.size} magnets=$magnets first=${events.take(2)}")
            assertTrue("Torrentio answered (magnets or a readable skip): $events", events.isNotEmpty())
            log("R36ADDONS_RESULT_A PASS")
        } finally {
            links.forEach { runCatching { StremioAddons.remove(ctx, it) } }
        }
    }

    @Test fun b_realVegaRepository() {
        val repo = "https://raw.githubusercontent.com/Zenda-Cross/vega-providers/main/manifest.json"
        val installed = ArrayList<String>()
        try {
            val r = runBlocking { UniversalAdd.add(ctx, repo) }.getOrThrow()
            log("VEGA add kind=${r.kind} msg='${r.message}'")
            assertEquals(UniversalAdd.Kind.VEGA_REPO, r.kind)
            val offered = runBlocking { EcosystemRegistry.available(ctx) }.filter { it.first.url == repo }
            log("VEGA offered=${offered.size} ${offered.take(12).map { it.second.id }}")
            assertTrue("the repository lists its providers", offered.size >= 10)
            var working = 0
            val report = ArrayList<String>()
            for ((rp, entry) in offered.take(6)) {
                val inst = runBlocking { EcosystemRegistry.install(ctx, rp, entry) }
                val p = inst.getOrNull()
                if (p == null) { report += "${entry.id}: install failed ${inst.exceptionOrNull()?.message}"; continue }
                installed += p.key
                val api = SourceHub.providers().firstOrNull { it.sourcePlugin == "yumeiro-bridge:vega:" + p.key }
                if (api == null) { report += "${entry.id}: not published"; continue }
                val row = api.mainPage.first()
                val home = runBlocking { withTimeoutOrNull(45_000) { runCatching { api.getMainPage(1, MainPageRequest(row.name, row.data, false)) } } }
                val posts = home?.getOrNull()?.items?.flatMap { it.list }.orEmpty()
                val search = runBlocking { withTimeoutOrNull(45_000) { runCatching { api.search("love") } } }?.getOrNull().orEmpty()
                val title = posts.firstOrNull()?.let { first ->
                    runBlocking { withTimeoutOrNull(45_000) { runCatching { api.load(first.url) } } }?.getOrNull()?.name
                }
                report += "${entry.id}: home=${posts.size}${home?.exceptionOrNull()?.let { " (" + it.message?.take(80) + ")" } ?: if (home == null) " (timeout)" else ""} search=${search.size} title=${title ?: "-"}"
                if (posts.isNotEmpty() && title != null) working++
            }
            report.forEach { log("VEGA $it") }
            log("VEGA working=$working of ${report.size}")
            assertTrue("no Vega provider answered: $report", working >= 1)
            log("R36ADDONS_RESULT_B PASS")
        } finally {
            installed.forEach { runCatching { EcosystemRegistry.uninstall(ctx, it) } }
            runCatching { EcosystemRegistry.removeRepo(ctx, repo) }
        }
    }
}
