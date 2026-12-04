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
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 19 on a real device: Hikari extension repositories.
 *  a. The real public repository (github.com/codegeasse1/hikari-extensions, repo.json): its anime `.hiki`
 *     extensions are installed (hash checked, extension scanner, read-only dex, PathClassLoader on
 *     Yumeiro's com.hikari.ext interface) and run as normal sources: Home rows from their catalogs,
 *     Solo Leveling found, opened, and playable links for episode 1.
 *  b. A local repository: a file whose hash doesn't match is refused, 18+ extensions are not offered
 *     while 18+ is off, `.cs3` entries and bundle files are not offered.
 * Before the fix Yumeiro did not recognise a Hikari repository (addRepo failed).
 */
@RunWith(AndroidJUnit4::class)
class GroupR28HikariDeviceTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val real = "https://raw.githubusercontent.com/codegeasse1/hikari-extensions/builds/repo.json"
    private lateinit var server: MockWebServer
    private lateinit var local: String
    private val added = ArrayList<String>()
    private fun log(m: String) = Log.i("YuR28Hikari", m)

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/h/repo.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """{"name":"Local Hikari","description":"t","plugins":[
                        {"name":"Yu Tampered","url":"/h/yutampered.hiki","version":1,"fileHash":"sha256-${"0".repeat(64)}","tvTypes":["series"]},
                        {"name":"Porn4Fans","url":"/h/porn4fans.hiki","version":1,"tvTypes":["movie"]},
                        {"name":"Phisher","url":"/h/phisher.hiki","version":1,"tvTypes":["movie"]},
                        {"name":"phisher-AnimePahe","url":"/h/phisher-AnimePahe.cs3","version":1,"tvTypes":["movie"]}]}""").build()
                "/h/yutampered.hiki" -> MockResponse.Builder().code(200).body("not the file the repository listed").build()
                else -> MockResponse.Builder().code(404).body("no").build()
            }
        }
        server.start()
        local = "http://${server.hostName}:${server.port}/h/repo.json"
    }

    @After fun tearDown() {
        for (u in added) {
            runCatching { EcosystemRegistry.state.value.installed.filter { it.repoUrl == u }.forEach { EcosystemRegistry.uninstall(ctx, it.key) } }
            runCatching { EcosystemRegistry.removeRepo(ctx, u) }
        }
        runCatching { server.close() }
    }

    @Test fun a_realHikariAnimeExtensionsFindAndPlaySoloLeveling() = runBlocking {
        val r = EcosystemRegistry.addRepo(ctx, real)
        assertTrue("repo added: ${r.exceptionOrNull()?.message}", r.isSuccess)
        added += real
        val offered = EcosystemRegistry.available(ctx).filter { it.first.url == real }
        log("offered ${offered.size}: ${offered.map { it.second.id }}")
        assertTrue("the repository offers its general extensions", offered.size >= 20)
        val want = listOf("justanime", "anikoto", "kyren", "animeav1", "miruro", "reanime")
        val apis = ArrayList<MainAPI>()
        for ((repo, entry) in offered.filter { it.second.id.lowercase() in want }) {
            val res = EcosystemRegistry.install(ctx, repo, entry)
            log("install ${entry.id}: ${res.exceptionOrNull()?.message ?: "ok"}")
            res.getOrNull()?.let { p -> SourceHub.providers().firstOrNull { it.name.startsWith(p.name) && SourceHub.ecosystemOf(it).name == "HIKARI" }?.let(apis::add) }
        }
        log("running ${apis.map { it.name + " rows=" + it.mainPage.map { m -> m.name } }} problems=${EcosystemRegistry.problems.value}")
        assertTrue("Hikari extensions load as Yumeiro sources: ${EcosystemRegistry.problems.value}", apis.isNotEmpty())

        val report = ArrayList<String>()
        var played: String? = null
        var homeRows = 0
        for (api in apis) {
            val res = runCatching {
                withTimeout(120_000) {
                    val home = runCatching { api.getMainPage(1, MainPageRequest(api.mainPage.first().name, api.mainPage.first().data, false)) }.getOrNull()
                    homeRows += home?.items?.count { it.list.isNotEmpty() } ?: 0
                    val hits = api.search("Solo Leveling", 1)!!.items
                    val hit = hits.firstOrNull { it.name.equals("Solo Leveling", true) } ?: hits.firstOrNull { it.name.contains("Solo Leveling", true) }
                        ?: error("no Solo Leveling in ${hits.take(5).map { it.name }}")
                    val show = api.load(hit.url)
                    val eps = (show as? TvSeriesLoadResponse)?.episodes.orEmpty()
                    val data = eps.firstOrNull { it.episode == 1 }?.data ?: eps.firstOrNull()?.data ?: error("no episodes (${show?.javaClass?.simpleName})")
                    val links = ArrayList<ExtractorLink>()
                    api.loadLinks(data, false, {}, { links += it })
                    "${api.name}: home=${home?.items?.firstOrNull()?.list?.size} '${hit.name}' ${eps.size} eps, ${links.size} links ${links.firstOrNull()?.url?.substringBefore('?')?.take(70)}" to links.size
                }
            }
            report += res.fold({ it.first }, { "${api.name}: ${it.javaClass.simpleName} ${it.message}" })
            if (played == null && (res.getOrNull()?.second ?: 0) > 0) played = res.getOrNull()!!.first
        }
        log("REAL ${report.joinToString(" || ")}")
        assertTrue("at least one Home row came from a Hikari catalog: $report", homeRows > 0)
        assertNotNull("a real Hikari anime extension finds Solo Leveling and returns playable links: $report", played)
    }

    @Test fun b_hashAdultCs3AndBundleRules() = runBlocking {
        val r = EcosystemRegistry.addRepo(ctx, local)
        assertTrue("repo added: ${r.exceptionOrNull()?.message}", r.isSuccess)
        added += local
        val offered = EcosystemRegistry.available(ctx).filter { it.first.url == local }.map { it.second.id }
        log("local offered $offered")
        assertEquals("18+, bundle and .cs3 entries aren't offered", listOf("yutampered"), offered)
        val (repo, entry) = EcosystemRegistry.available(ctx).first { it.first.url == local }
        val res = EcosystemRegistry.install(ctx, repo, entry)
        log("tampered: ${res.exceptionOrNull()?.message}")
        assertFalse("a file that doesn't match its listed hash is refused", res.isSuccess)
        assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("hash"))
    }
}
