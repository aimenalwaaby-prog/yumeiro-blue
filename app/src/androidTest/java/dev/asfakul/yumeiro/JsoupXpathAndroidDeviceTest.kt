/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.OnlineErrors
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Item 59 on a real Android runtime (the JVM unit tests use the JDK's DOM, which never had the bug).
 *
 * Extensions call jsoup's `selectXpath` on the pages they load. jsoup 1.24 copied the page's `<!DOCTYPE>` into
 * Android's built-in DOM, whose doctype node has no owner document, so every query on such a page threw
 * "Attempt to invoke virtual method 'java.util.Map org.apache.harmony.xml.dom.DocumentImpl.getUserDataMap(...)' on a
 * null object reference" and the title page said "Couldn't open this title". The build-time fix in
 * buildSrc/JsoupW3cDoctypeFix.kt drops that one step.
 */
@RunWith(AndroidJUnit4::class)
class JsoupXpathAndroidDeviceTest {
    private val page = """
        <!DOCTYPE html>
        <html><head><title>Solo Leveling</title></head>
        <body>
          <div class="episodes">
            <a class="ep" href="/watch/solo-leveling/1">Episode 1</a>
            <a class="ep" href="/watch/solo-leveling/2">Episode 2</a>
          </div>
          <iframe id="player" src="https://cdn.example/embed/42"></iframe>
        </body></html>
    """.trimIndent()

    @Test fun a_xpathOnPageWithDoctype() {
        val doc = Jsoup.parse(page, "https://site.example/")
        val eps = doc.selectXpath("//div[@class='episodes']/a")
        Log.i("YuXpath", "doc query -> ${eps.size}")
        assertEquals(2, eps.size)
        assertEquals("/watch/solo-leveling/2", eps[1].attr("href"))
        // From an element too (context node path), and the same on a doctype-less page.
        val body = doc.body()
        assertEquals("https://cdn.example/embed/42", body.selectXpath("//iframe[@id='player']").attr("src"))
        assertEquals(1, Jsoup.parse("<p><b>x</b></p>").selectXpath("//b").size)
        // Text nodes (typed query) still map back to jsoup nodes.
        val texts = doc.selectXpath("//a[@class='ep']/text()", org.jsoup.nodes.TextNode::class.java)
        assertEquals(listOf("Episode 1", "Episode 2"), texts.map { it.text() })
    }

    @Test fun b_rawJavaCrashTextIsNeverShown() {
        val npe = NullPointerException("Attempt to invoke virtual method 'java.util.Map org.apache.harmony.xml.dom." +
            "DocumentImpl.getUserDataMap(org.apache.harmony.xml.dom.NodeImpl)' on a null object reference")
        val msg = OnlineErrors.friendly(RuntimeException(npe))
        Log.i("YuXpath", "friendly -> $msg")
        assertFalse(msg.contains("Attempt to invoke"))
        assertFalse(msg.contains("harmony"))
        assertTrue(msg.isNotBlank())
    }
}
