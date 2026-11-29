/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.addons.AdFilterLists
import dev.asfakul.yumeiro.addons.AddonBackups
import dev.asfakul.yumeiro.addons.AddonManager
import dev.asfakul.yumeiro.addons.AddonVersions
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionScanner
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** R28 items 43–45: add-on versions, updates, rollback copies, filter lists and the bundled library list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR28AddonsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun versionsCompareLikeRepositoriesMeanThem() {
        assertTrue(AddonVersions.compare("1.10", "1.9") > 0)
        assertTrue(AddonVersions.compare("v2.0", "1.9.9") > 0)
        assertEquals(0, AddonVersions.compare("1.0", "1"))
        assertEquals(0, AddonVersions.compare("1.0.0", "v1"))
        assertTrue(AddonVersions.compare("1.0", "1.0-beta") > 0)
        assertTrue(AddonVersions.compare("0.4.1-beta", "0.4.0") > 0)
        assertTrue(AddonVersions.compare("12", "9") > 0)
        assertTrue(AddonVersions.newer("1.0.1", "1.0.0"))
        assertFalse(AddonVersions.newer("1.0.0", "1.0.0"))
        assertFalse(AddonVersions.newer("", "1.0.0"))
        assertFalse(AddonVersions.newer("0.9", "1.0"))
    }

    private fun report(vararg danger: String, readable: Boolean = true) = ExtensionScanner.Report(
        level = if (danger.isEmpty()) ExtensionScanner.Level.SAFE else ExtensionScanner.Level.DANGER,
        findings = danger.map { ExtensionScanner.Finding(ExtensionScanner.Level.DANGER, it, "") },
        readable = readable,
    )

    @Test fun anAutomaticUpdateWithTheSameRiskGoesAhead() {
        // Before item 43 every CloudStream extension that already loaded a helper library was held back forever.
        assertTrue(ExtensionReview.sameRisk(report("Loads native code"), report("Loads native code")))
        assertTrue(ExtensionReview.sameRisk(report(), report("Loads native code")))
        // A new red finding still holds the update back, and so does a first install.
        assertFalse(ExtensionReview.sameRisk(report("Loads native code", "Reads SMS"), report("Loads native code")))
        assertFalse(ExtensionReview.sameRisk(report("Loads native code"), null))
        assertFalse(ExtensionReview.sameRisk(report("Loads native code", readable = false), report("Loads native code")))
    }

    private fun novel(id: String, v: String, owner: String? = null) = NovelPlugin(id, id, "https://$id.example", "en", v, "https://r.example/$id.js", "", owner = owner)

    @Test fun novelUpdatesComeOnlyFromNewerVersionsOfNovelsOwnPlugins() {
        val installed = listOf(novel("a", "1.0.0"), novel("b", "2.0.0"), novel("c", "1.0.0", owner = "Script sources"))
        val offered = listOf(novel("a", "1.0.1"), novel("b", "1.9.0"), novel("c", "9.0.0"))
        val u = NovelSources.updatesFrom(installed, offered)
        assertEquals(listOf("a"), u.map { it.first.id })
        assertEquals("1.0.1", u.single().second.version)
    }

    @Test fun aKeptEarlierVersionRoundTrips() {
        AddonBackups.clearAll(ctx)
        val src = File(ctx.cacheDir, "plugin.js").apply { writeText("v1") }
        assertNull(AddonBackups.read(ctx, "script", "repo/one"))
        AddonBackups.save(ctx, "script", "repo/one", "1.0.0", "{\"id\":\"one\"}", src)
        val s = AddonBackups.read(ctx, "script", "repo/one")!!
        assertEquals("1.0.0", s.version)
        assertEquals("{\"id\":\"one\"}", s.meta)
        assertEquals("v1", AddonBackups.payload(ctx, "script", "repo/one").readText())
        // A later save replaces the copy (one earlier version per add-on).
        src.writeText("v2"); AddonBackups.save(ctx, "script", "repo/one", "2.0.0", "{}", src)
        assertEquals("2.0.0", AddonBackups.read(ctx, "script", "repo/one")!!.version)
        assertEquals("v2", AddonBackups.payload(ctx, "script", "repo/one").readText())
        // Folders are kept too.
        val dir = File(ctx.cacheDir, "pkg").apply { mkdirs(); File(this, "index.js").writeText("x") }
        AddonBackups.save(ctx, "script", "folder", "3", "{}", dir)
        assertEquals("x", File(AddonBackups.payload(ctx, "script", "folder"), "index.js").readText())
        assertTrue(AddonBackups.totalBytes(ctx) > 0)
        AddonBackups.clearAll(ctx)
        assertEquals(0L, AddonBackups.totalBytes(ctx))
        assertNull(AddonBackups.read(ctx, "script", "repo/one"))
    }

    private val sample = """
        [Adblock Plus 2.0]
        ! Title: sample
        ||ads.example.com^
        ||pop.example.net^${'$'}popup,third-party
        ||tracker.example.org^${'$'}script
        ||cdn.example.com^${'$'}domain=foo.com
        ||only.example.com/path^
        @@||good.ads.example.com^
        ||weird*.example.com^
        example.com##.banner-ad
        example.com,other.org##div[id^="pop"]
        ~skip.com##.x
        example.com##+js(nowebrtc)
        example.com##.a:has-text(Ad)
        ##.global
    """.trimIndent()

    @Test fun filterListsParseHostRulesAndCosmeticRules() {
        val r = AdFilterLists.parse(sample)
        assertEquals(setOf("ads.example.com", "pop.example.net", "tracker.example.org"), r.block)
        assertEquals(setOf("good.ads.example.com"), r.allow)
        assertTrue(AdFilterLists.blocks(r, "ads.example.com"))
        assertTrue(AdFilterLists.blocks(r, "x.ads.example.com"))
        assertFalse(AdFilterLists.blocks(r, "good.ads.example.com"))
        assertFalse(AdFilterLists.blocks(r, "example.com"))
        assertFalse(AdFilterLists.blocks(r, "cdn.example.com"))
        assertEquals(listOf(".banner-ad", "div[id^=\"pop\"]"), AdFilterLists.selectorsFor(r, "www.example.com"))
        assertEquals(listOf("div[id^=\"pop\"]"), AdFilterLists.selectorsFor(r, "other.org"))
        assertTrue(AdFilterLists.selectorsFor(r, "skip.com").isEmpty())
    }

    @Test fun theBundledLibraryListMatchesTheBuild() {
        val toml = sequenceOf(File("../gradle/libs.versions.toml"), File("gradle/libs.versions.toml")).first { it.exists() }.readText()
        fun v(key: String) = toml.lineSequence().map { it.trim() }.first { it.startsWith("$key = \"") }.substringAfter('"').substringBefore('"')
        val want = mapOf(
            "Media3 (ExoPlayer)" to "media3", "NextLib FFmpeg decoders" to "nextlib", "CloudStream library" to "cloudstreamLibrary",
            "NewPipe Extractor" to "newpipeExtractor", "libtorrent4j (Java part)" to "libtorrent4j", "OkHttp" to "okhttp",
            "NiceHttp" to "nicehttp", "Jackson" to "jackson", "Coil" to "coil", "UnifiedPush connector" to "unifiedpush", "Kotlin" to "kotlin",
        )
        val listed = AddonManager.BUNDLED.associate { it.first to it.second }
        for ((name, key) in want) assertEquals(name, v(key), listed[name])
    }
}
