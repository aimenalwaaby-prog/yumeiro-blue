/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r34

import dev.asfakul.yumeiro.network.AutoBypassInterceptor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

/** r34 item 19: extensions' POST calls to a firewall-blocked host get the encrypted-DNS retry too. */
class FirewallRetryTest {
    @Test fun postRetriedWhenConnectionRefusedBeforeSending() {
        assertTrue(AutoBypassInterceptor.canRetry("POST", IOException("x", ConnectException("Failed to connect"))))
        assertTrue(AutoBypassInterceptor.canRetry("POST", SSLHandshakeException("Connection closed by peer")))
        assertTrue(AutoBypassInterceptor.canRetry("POST", SocketTimeoutException("failed to connect to /1.2.3.4 after 15000ms")))
    }

    @Test fun postNotRetriedWhenTheBodyMayHaveBeenSent() {
        assertFalse(AutoBypassInterceptor.canRetry("POST", SocketException("Connection reset")))
        assertFalse(AutoBypassInterceptor.canRetry("POST", SocketTimeoutException("timeout")))
    }

    @Test fun getStillRetriedOnResets() {
        assertTrue(AutoBypassInterceptor.canRetry("GET", SocketException("Connection reset")))
        assertFalse(AutoBypassInterceptor.canRetry("GET", IOException("unexpected end of stream")))
    }
}
