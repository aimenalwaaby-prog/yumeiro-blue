/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r34 item 28 (critical): "Show videos from" lists every video source of every ecosystem, each with the
 * name of the ecosystem it comes from. Two ecosystems shipping a source with the same name must both be
 * listed, and each keeps its own label (the label was looked up by display name, so the renamed one showed
 * "CloudStream" and a same-named one took the other's label).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShowVideosFromEveryProviderTest {
    private fun api(n: String) = object : MainAPI() {
        override var name: String = n
        override val supportedTypes: Set<TvType> = setOf(TvType.Movie)
    }

    private val ecos = SourceHub.Ecosystem.entries.filter { it != SourceHub.Ecosystem.CLOUDSTREAM && it != SourceHub.Ecosystem.MIHON }
    private fun bridge(e: SourceHub.Ecosystem) = "yu_r34_28_${e.name}"

    @After fun tearDown() { ecos.forEach { SourceHub.remove(bridge(it)) } }

    @Test fun everyEcosystemIsListedWithItsOwnLabel() {
        ecos.forEach { e -> SourceHub.publishVideo(bridge(e), e, listOf(api("R34 ${e.label}"), api("R34 Same"))) }
        val listed = ExtensionManager.providers().filter { it.name.startsWith("R34 ") }
        // One own source per ecosystem plus every copy of the shared name.
        assertEquals("every published source is offered: ${listed.map { it.name }}", ecos.size * 2, listed.size)
        val wrong = listed.filter { a -> ecos.none { e -> SourceHub.ecosystemOf(a) == e && (a.name == "R34 ${e.label}" || a.name.startsWith("R34 Same")) } }
        assertEquals("no source shows another ecosystem's name", emptyList<String>(), wrong.map { it.name })
        ecos.forEach { e ->
            val own = listed.single { it.name == "R34 ${e.label}" }
            assertEquals(e, SourceHub.ecosystemOf(own))
        }
        val same = listed.filter { it.name.startsWith("R34 Same") }
        assertEquals("each same-named copy keeps its own ecosystem", ecos.toSet(), same.map { SourceHub.ecosystemOf(it) }.toSet())
    }
}
