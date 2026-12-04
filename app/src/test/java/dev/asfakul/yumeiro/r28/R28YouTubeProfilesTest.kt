/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.profiles.ProfileWebView
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtAccount
import dev.asfakul.yumeiro.youtube.YtDiscovery
import dev.asfakul.yumeiro.youtube.YtFeed
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtTopics
import dev.asfakul.yumeiro.youtube.music.YmBrowse
import dev.asfakul.yumeiro.youtube.music.YtMusicApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R28-33: each profile has its own YouTube account, topics, saved feeds and web sign-ins; nothing of one profile
 * shows in another. Switching profile restarts the app, modelled here by [switchTo] (select + reload).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R28YouTubeProfilesTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val cookieA = "SID=sid-a; SAPISID=sap-a; HSID=h-a"

    @Before fun setUp() { Profiles.resetForTests(ctx); YtAccount.resetForTests() }
    @After fun tearDown() {
        runCatching { YtAccount.signOut(ctx) }
        Profiles.resetForTests(ctx); YtAccount.resetForTests()
    }

    private fun switchTo(id: String) { Profiles.select(ctx, id); YtAccount.resetForTests(); YtAccount.init(ctx) }

    @Test fun accountIsThePerProfileOne() {
        val kid = Profiles.add(ctx, "Kids", AccentTone.AO)
        switchTo(Profiles.DEFAULT)
        assertTrue(YtAccount.save(ctx, cookieA))
        assertTrue(YtAccount.state.value.signedIn)
        switchTo(kid.id)
        assertFalse("the default profile's YouTube account leaked into Kids", YtAccount.state.value.signedIn)
        assertFalse(YtAccount.active())
        YtAccount.setMode(ctx, YtAccount.Mode.ALWAYS)
        switchTo(Profiles.DEFAULT)
        assertTrue("the default profile lost its own account", YtAccount.state.value.signedIn)
        assertEquals("mode is per profile", YtAccount.Mode.WHEN_BLOCKED, YtAccount.state.value.mode)
        assertEquals("the default profile keeps the key from before profiles", "yt_cookie", YtAccount.secretKey(Profiles.DEFAULT))
        assertNotEquals(YtAccount.secretKey(Profiles.DEFAULT), YtAccount.secretKey(kid.id))
    }

    @Test fun removingAProfileTakesItsAccount() {
        val kid = Profiles.add(ctx, "Kids", AccentTone.AO)
        switchTo(kid.id)
        assertTrue(YtAccount.save(ctx, cookieA))
        assertEquals(YtAccount.sanitize(cookieA), OnlineSettings.secret(YtAccount.secretKey(kid.id)))
        switchTo(Profiles.DEFAULT)
        assertTrue(Profiles.remove(ctx, kid.id))
        assertNull("a removed profile's YouTube cookie stayed on the phone", OnlineSettings.secret(YtAccount.secretKey(kid.id)))
    }

    @Test fun topicsArePerProfile() {
        val kid = Profiles.add(ctx, "Kids", AccentTone.AO)
        Profiles.select(ctx, Profiles.DEFAULT)
        YtTopics.save(ctx, false, listOf("Frieren"))
        Profiles.select(ctx, kid.id)
        assertEquals("a new profile starts with the default topics", YtDiscovery.DEFAULT_VIDEO_TOPICS, YtTopics.load(ctx, false))
        YtTopics.save(ctx, false, listOf("Dinosaurs"))
        Profiles.select(ctx, Profiles.DEFAULT)
        assertEquals(listOf("Frieren"), YtTopics.load(ctx, false))
        assertTrue("yt_topics" in Profiles.SCOPED_PREFS && "yt_account" in Profiles.SCOPED_PREFS)
    }

    @Test fun savedFeedsAndMusicHomeAreKeyedByProfile() {
        val f = YtFeed(YtFeed.Kind.QUERY, "frieren", "Frieren", "Your topic", false)
        assertEquals("default profile: the old key, nothing moves on update", f.id, YouTube.savedFeedKey(f, Profiles.DEFAULT))
        assertNotEquals(YouTube.savedFeedKey(f, Profiles.DEFAULT), YouTube.savedFeedKey(f, "7"))
        val kid = Profiles.add(ctx, "Kids", AccentTone.AO)
        Profiles.select(ctx, Profiles.DEFAULT)
        val mine = YtMusicApi.savedKey(YmBrowse(YtMusicApi.HOME))
        Profiles.select(ctx, kid.id)
        assertNotEquals("one profile's saved YouTube Music Home showed in another", mine, YtMusicApi.savedKey(YmBrowse(YtMusicApi.HOME)))
    }

    @Test fun webSignInsHaveAFolderPerProfile() {
        assertNull("the default profile keeps the WebView folder from before profiles", ProfileWebView.suffix(Profiles.DEFAULT))
        assertEquals("p3", ProfileWebView.suffix("3"))
        assertNotEquals(ProfileWebView.suffix("3"), ProfileWebView.suffix("4"))
    }

    private fun v(id: String, channel: String, views: Long, live: Boolean = false) =
        YtItem(id, "https://www.youtube.com/watch?v=$id", "Video $id", channel, views = views, live = live)

    @Test fun risingKeepsSmallerNewChannelsOncePerChannel() {
        val items = listOf(v("1", "Big Studio", 9_000_000), v("2", "Tiny Maker", 4_200), v("3", "Tiny Maker", 900),
            v("4", "Known Fav", 2_000), v("5", "Live Guy", 10, live = true), v("6", "No Count", -1), v("7", "Rising Art", 150_000))
        val got = YtDiscovery.rising(items, known = listOf("Known Fav"))
        assertEquals(listOf("2", "7"), got.map { it.id })
    }

    @Test fun planHasOneRisingRowOnTheProfilesOwnInterest() {
        val f = YtDiscovery.plan(YtDiscovery.Input(false, emptyList(), listOf("Frieren", "AMV"), emptyList(), rotation = 3))
        val rising = f.filter { it.kind == YtFeed.Kind.RISING }
        assertEquals(1, rising.size)
        assertEquals("frieren", YtDiscovery.fold(rising[0].arg))
        assertFalse(rising[0].pages)
        val capped = YtDiscovery.plan(YtDiscovery.Input(false, emptyList(), (1..20).map { "topic $it" }, emptyList(), 1, maxFeeds = 4))
        assertTrue("the smaller-channels row is not pushed out by many topics", capped.any { it.kind == YtFeed.Kind.RISING })
        val none = YtDiscovery.plan(YtDiscovery.Input(true, emptyList(), emptyList(), emptyList(), rotation = 9))
        assertEquals("a new profile still gets one, from the explore pool", 1, none.count { it.kind == YtFeed.Kind.RISING })
    }
}
