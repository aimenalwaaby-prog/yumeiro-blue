/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** R28-26: servers that played before go first, servers that failed go last, and the memory survives a restart. */
@RunWith(RobolectricTestRunner::class)
class R28ServerMemoryTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun l(name: String) = OnlineLink(name, name, "https://x/$name", null, 720, true, false, emptyMap())

    @Before fun setUp() { ServerMemory.resetForTest(); ctx.getSharedPreferences("yumeiro_server_memory", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun rememberedServersOrderTheList() {
        val links = listOf(l("Alpha"), l("Bravo"), l("Charlie"))
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), OnlineRepository.sortLinks(links, memoryApi = "Ext").map { it.name })
        ServerMemory.played(ctx, "Ext", l("Charlie 1080p"))
        ServerMemory.failed(ctx, "Ext", l("Alpha"))
        assertEquals(listOf("Charlie", "Bravo", "Alpha"), OnlineRepository.sortLinks(links, memoryApi = "Ext").map { it.name })
        // Another extension is not affected; nor is a call without memory.
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), OnlineRepository.sortLinks(links, memoryApi = "Other").map { it.name })
    }

    @Test fun survivesRestart() {
        ServerMemory.played(ctx, "Ext", l("Bravo"))
        val f = ServerMemory::class.java.getDeclaredField("loaded").apply { isAccessible = true }
        ServerMemory.resetForTest(); f.setBoolean(ServerMemory, false)
        ServerMemory.ensureLoaded(ctx)
        assertEquals(1, ServerMemory.bucket("Ext", l("Bravo")))
    }
}
