package dev.asfakul.yumeiro.r44

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.addons.AddonManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r44 N17: the add-on auto-update gate is kept per profile; the default profile keeps the old key. */
@RunWith(RobolectricTestRunner::class)
class GroupR44ExtAutoUpdateTest {
    @Test fun defaultProfileKeepsTheOldGateKey() {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("last_auto", AddonManager.lastAutoKey(c))
    }
}
