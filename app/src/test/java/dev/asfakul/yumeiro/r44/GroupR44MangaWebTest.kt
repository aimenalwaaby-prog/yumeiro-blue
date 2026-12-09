/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.sources.manga.MangaWeb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r44 (owner): "Open in browser" on the manga page needs the title's web address. */
class GroupR44MangaWebTest {
    @Test fun absoluteAddressIsKept() {
        assertEquals("https://site.example/manga/1", MangaWeb.join("https://other.example", "https://site.example/manga/1"))
        assertEquals("http://site.example/m", MangaWeb.join(null, " http://site.example/m "))
    }

    @Test fun pathIsJoinedToTheSourceAddressWithOneSlash() {
        assertEquals("https://site.example/manga/1", MangaWeb.join("https://site.example/", "/manga/1"))
        assertEquals("https://site.example/manga/1", MangaWeb.join("https://site.example", "manga/1"))
    }

    @Test fun noWebAddressWhenThereIsNoWebsite() {
        assertNull(MangaWeb.join(null, "/manga/1"))
        assertNull(MangaWeb.join("", "/manga/1"))
        assertNull(MangaWeb.join("content://local", "/manga/1"))
        assertNull(MangaWeb.join("https://site.example", ""))
    }
}
