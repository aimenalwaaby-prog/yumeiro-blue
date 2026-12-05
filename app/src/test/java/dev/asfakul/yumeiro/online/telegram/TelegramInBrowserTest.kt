package dev.asfakul.yumeiro.online.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r34 item 3: a Telegram post in the stream browser goes the native way; service-worker addresses are never streams. */
class TelegramInBrowserTest {
    @Test fun postPagesMapToTheNativeLink() {
        assertEquals("https://t.me/somechan/42", TelegramInBrowser.post("https://t.me/somechan/42")?.let(TelegramInBrowser::link))
        assertEquals("https://t.me/somechan/42", TelegramInBrowser.post("https://t.me/s/somechan/42?single")?.let(TelegramInBrowser::link))
        assertNull(TelegramInBrowser.post("https://t.me/s/somechan"))
        assertNull(TelegramInBrowser.post("https://example.com/somechan/42"))
        assertNull(TelegramInBrowser.post(null))
    }

    @Test fun telegramWebServiceWorkerAddressesAreNotStreams() {
        assertTrue(TelegramInBrowser.isWebVirtual("https://web.telegram.org/k/stream/%7B%22dcId%22%3A4%7D"))
        assertTrue(TelegramInBrowser.isWebVirtual("https://web.telegram.org/a/progressive/document5123"))
        assertFalse(TelegramInBrowser.isWebVirtual("https://cdn4.telesco.pe/file/abc.mp4?token=x"))
        assertFalse(TelegramInBrowser.isWebVirtual("https://web.telegram.org/k/"))
        assertTrue(TelegramInBrowser.isTelegramWeb("https://web.telegram.org/k/#@somechan"))
        assertFalse(TelegramInBrowser.isTelegramWeb("https://t.me/somechan"))
    }

    @Test fun captureNeverOffersAServiceWorkerAddress() {
        val cap = dev.asfakul.yumeiro.ui.screens.stream.PageStreamCapture()
        assertNull(cap.onPageMedia("https://web.telegram.org/a/progressive/document5123", "element"))
        assertTrue(cap.onPageMedia("https://cdn4.telesco.pe/file/abc.mp4?token=x", "element") != null)
    }
}
