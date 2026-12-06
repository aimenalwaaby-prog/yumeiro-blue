/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.online.anticipation.Anticipator
import dev.asfakul.yumeiro.online.anticipation.NextVault
import dev.asfakul.yumeiro.online.anticipation.VaultData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r37 item 16: the next-episode vault keeps prepared links on disk, per profile, for 7 days. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NextVaultTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val day = 24 * 60 * 60_000L

    private fun prepared(ep: String, at: Long) = Anticipator.Prepared(
        key = Anticipator.episodeKey("Api", "https://s/show", "", ep),
        links = listOf(
            OnlineLink("Server A", "Api", "https://cdn/$ep.m3u8", "https://s/", 1080, true, false, mapOf("Origin" to "https://s"),
                audioTracks = listOf("https://cdn/$ep-ja.m4a" to emptyMap())),
            OnlineLink("Server B", "Api", "https://cdn/$ep.mp4", null, 720, false, false, emptyMap(), via = "Other"),
        ),
        subtitles = listOf(OnlineSubtitle("en", "https://cdn/$ep.vtt", emptyMap()), OnlineSubtitle("bn", "file://t.vtt", emptyMap(), auto = true)),
        others = listOf("Other"), ownHad = true, at = at,
    )

    @Before fun clean() { NextVault.resetForTest(); NextVault.clear(ctx); NextVault.flush() }

    @Test fun aPreparedSetComesBackWhole() {
        val p = prepared("e2", 1_000)
        val back = VaultData.prepared(VaultData.of(p, "Api|https://s/show"))
        assertEquals(p.key, back.key)
        assertEquals(p.links, back.links) // OnlineLink equality: url, name, source, referer, quality, kind, headers
        assertEquals(p.links.map { it.audioTracks }, back.links.map { it.audioTracks })
        assertEquals(listOf(null, "Other"), back.links.map { it.via })
        assertEquals("Yumeiro's own translations are not kept", listOf("en"), back.subtitles.map { it.language })
        assertEquals(p.others, back.others); assertEquals(p.at, back.at)
    }

    @Test fun keptAtLeastAndAtMostSevenDays() {
        val e = VaultData.of(prepared("e2", 10 * day), "S")
        val d = VaultData().put(e)
        assertNotNull("20 minutes later (the old memory limit)", d.get(e.key, 10 * day + 21 * 60_000))
        assertNotNull("6 days later", d.get(e.key, 16 * day))
        assertNull("7 days later", d.get(e.key, 17 * day))
        assertTrue(d.cleaned(17 * day).entries.isEmpty())
    }

    @Test fun aRollingWindowPerSeries() {
        var d = VaultData()
        for (i in 1..6) d = d.put(VaultData.of(prepared("e$i", i * 1_000L), "S"))
        d = d.put(VaultData.of(prepared("x1", 99_000).copy(key = "Other|x|"), "T"))
        assertEquals(VaultData.MAX_PER_SERIES, d.entries.values.count { it.series == "S" })
        assertEquals("newest kept", listOf("e3", "e4", "e5", "e6").map { Anticipator.episodeKey("Api", "https://s/show", "", it) }.toSet(),
            d.entries.values.filter { it.series == "S" }.map { it.key }.toSet())
        assertEquals(1, d.entries.values.count { it.series == "T" })
    }

    @Test fun onDiskAcrossARestartAndUsedOnce() {
        val now = System.currentTimeMillis()
        val p = prepared("e2", now)
        NextVault.put(ctx, p, "Api|https://s/show")
        NextVault.flush()
        NextVault.resetForTest() // a restart: read again from the file
        val f = dev.asfakul.yumeiro.profiles.Profiles.file(ctx, NextVault.FILE)
        assertTrue(f.isFile)
        assertNotNull(NextVault.peek(ctx, p.key))
        val back = NextVault.take(ctx, p.key)
        assertEquals(p.links, back?.links)
        assertNull("taken once", NextVault.take(ctx, p.key))
        NextVault.flush(); NextVault.resetForTest()
        assertNull("the take is saved too", NextVault.peek(ctx, p.key))
    }

    @Test fun anOldSetIsNotUsed() {
        val p = prepared("e3", System.currentTimeMillis() - 8 * day)
        NextVault.put(ctx, p, "S")
        assertNull(NextVault.take(ctx, p.key))
    }

    @Test fun switchingTheFeatureOffEmptiesTheVault() {
        val p = prepared("e4", System.currentTimeMillis())
        NextVault.put(ctx, p, "S")
        dev.asfakul.yumeiro.online.anticipation.AnticipationPrefs.setEnabled(ctx, false)
        assertNull(NextVault.peek(ctx, p.key))
        dev.asfakul.yumeiro.online.anticipation.AnticipationPrefs.setEnabled(ctx, true)
    }
}
