/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r35

import dev.asfakul.yumeiro.stream.MediaKind
import dev.asfakul.yumeiro.ui.screens.stream.PageStreamCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R35 item 7: cinefreak.net's player (vidzer, in a frame) fetches the whole MKV itself and feeds it to MediaSource:
 * the address has no extension and the `<video>` shows a blob:. The frame's own fetch proves it is a file.
 */
class CinefreakCaptureTest {
    private val file = "https://vz.example.net/v/AbCdEf0123?t=ticket"

    @Test fun aFileTheFrameFetchedIsOfferedWithItsFrameAsReferer() {
        val cap = PageStreamCapture()
        val c = cap.onPageFile(file, "https://vz.example.net/e/xyz?autoplay=1", 1_400_000_000L)
        assertNotNull("the fetched MKV is offered", c)
        assertEquals(MediaKind.VIDEO, c!!.kind)
        assertEquals("https://vz.example.net/e/xyz?autoplay=1", c.headers["Referer"])
        assertNull("offered once", cap.onPageFile(file, null, null))
        assertEquals(1, cap.all().size)
    }

    @Test fun smallInitFilesAreNotTheStream() {
        assertNull(PageStreamCapture().onPageFile(file, null, 600_000L))
    }

    @Test fun pageTapReportsContainersFromFetchAndXhr() {
        val js = PageStreamCapture.MEDIA_TAP_JS
        assertTrue("Matroska magic", "0x1A" in js && "0xDF" in js && "0xA3" in js)
        assertTrue("MP4 ftyp", "'ftyp'" in js)
        assertTrue("reports through the bridge", "MTFinder.onFile" in js)
    }

    @Test fun extensionLinksGetHikarisFullBudget() {
        assertTrue(dev.asfakul.yumeiro.online.OnlineRepository.LINKS_TIMEOUT >= 120_000L)
    }

    /** R35b: like CloudStream and Hikari, an extension's own declared budget wins (5 s..8 min); none = 2 min. */
    @Test fun extensionDeclaredBudgetIsHonoured() {
        val r = dev.asfakul.yumeiro.online.OnlineRepository
        assertEquals(120_000L, r.budgetMs(null, r.LOAD_TIMEOUT))
        assertEquals(300_000L, r.budgetMs(300_000L, r.LINKS_TIMEOUT))
        assertEquals(480_000L, r.budgetMs(3_600_000L, r.LINKS_TIMEOUT))
        assertEquals(5_000L, r.budgetMs(10L, r.LOAD_TIMEOUT))
    }
}
