/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtAccount
import dev.asfakul.yumeiro.youtube.YtDiscovery
import dev.asfakul.yumeiro.youtube.YtFeed
import dev.asfakul.yumeiro.youtube.YtTopics
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 33 on a real phone / TV: the YouTube account (sealed with the real Android Keystore) and topics are the
 * open profile's own, and the "Smaller channels" row finds smaller creators live from YouTube.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28YouTubeProfilesDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR28YtProfiles", s)

    @Test fun a_accountAndTopicsStayInTheirProfile() {
        val before = Profiles.currentId(ctx)
        val kid = Profiles.add(ctx, "YuKids" + (System.currentTimeMillis() % 10_000), AccentTone.AO)
        try {
            Profiles.select(ctx, kid.id); YtAccount.resetForTests(); YtAccount.init(ctx)
            assertFalse("a new profile starts signed out", YtAccount.state.value.signedIn)
            assertTrue(YtAccount.save(ctx, "SID=dev-sid; SAPISID=dev-sap"))
            YtTopics.save(ctx, false, listOf("Dinosaurs"))
            Profiles.select(ctx, before); YtAccount.resetForTests(); YtAccount.init(ctx)
            val leaked = YtAccount.state.value.signedIn && OnlineSettings.secret(YtAccount.secretKey(before)) == null
            log("YTPROF_RESULT leak=$leaked topics=${YtTopics.load(ctx, false)}")
            assertFalse("Kids' YouTube account showed in the other profile", leaked)
            assertFalse("Kids' topics showed in the other profile", "Dinosaurs" in YtTopics.load(ctx, false))
            Profiles.select(ctx, kid.id); YtAccount.resetForTests(); YtAccount.init(ctx)
            assertTrue("Kids lost its own account", YtAccount.state.value.signedIn)
            assertEquals(listOf("Dinosaurs"), YtTopics.load(ctx, false))
        } finally {
            Profiles.select(ctx, before)
            Profiles.remove(ctx, kid.id)
            YtAccount.resetForTests(); YtAccount.init(ctx)
        }
        assertNull("the removed profile's cookie stayed", OnlineSettings.secret(YtAccount.secretKey(kid.id)))
    }

    @Test fun b_smallerChannelsRowFindsSmallerCreatorsLive() = runBlocking {
        val feed = YtFeed(YtFeed.Kind.RISING, "anime openings", "Anime openings", "Smaller channels", music = false)
        val t0 = System.currentTimeMillis()
        val page = withTimeoutOrNull(90_000) { runCatching { YouTube.feed(ctx, feed, force = true) }.onFailure { log("YTPROF_RESULT error=$it") }.getOrNull() }
        val items = page?.items.orEmpty()
        log("YTPROF_RESULT rising items=${items.size} ms=${System.currentTimeMillis() - t0} " +
            items.take(8).joinToString(" | ") { "${it.channel}:${it.views}" })
        assertTrue("no smaller-channel videos for \"anime openings\"", items.isNotEmpty())
        assertTrue("a video above the view limit", items.all { it.views in 0..YtDiscovery.RISING_MAX_VIEWS })
        assertEquals("one video per channel", items.size, items.map { YtDiscovery.fold(it.channel) }.toSet().size)
    }
}
