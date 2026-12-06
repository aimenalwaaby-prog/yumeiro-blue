/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r36

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.ui.screens.youtube.YtPlaylistsPane
import dev.asfakul.yumeiro.ui.screens.youtube.YtSubscribeButton
import dev.asfakul.yumeiro.ui.theme.AccentTone
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtPlaylists
import dev.asfakul.yumeiro.youtube.YtSubs
import dev.asfakul.yumeiro.youtube.YtWatch
import dev.asfakul.yumeiro.youtube.ytUpNext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r36 B7 (#74-7) "subscribe channels (something similar) and make a playlist of YT videos": local follows and
 * local video playlists, per profile; a playlist plays in its own order.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YtSubsPlaylistsTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val ch = "https://www.youtube.com/channel/UCabc"
    private fun v(id: String) = YtItem(id, "https://www.youtube.com/watch?v=$id", "Video $id", "Chan", ch, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    private fun reload() { YtSubs.unloadForTests(); YtPlaylists.unloadForTests() }

    @Before fun clean() { Profiles.resetForTests(ctx); reload(); ctx.deleteSharedPreferences("yt_library") }
    @After fun done() { Profiles.resetForTests(ctx); reload(); ctx.deleteSharedPreferences("yt_library") }

    @Test fun subscribeKeepsTheChannelAcrossRestartsAndUnsubscribes() {
        assertTrue(YtSubs.toggle(ctx, ch, "Chan", "https://yt3.ggpht.com/a"))
        reload()
        assertTrue("saved on the phone", YtSubs.isSubscribed(ctx, "$ch/"))
        assertTrue("m. links and a trailing slash are the same channel", YtSubs.isSubscribed(ctx, "https://m.youtube.com/channel/UCabc"))
        assertEquals("Chan", YtSubs.load(ctx).single().name)
        assertFalse(YtSubs.toggle(ctx, ch, "Chan", null))
        reload()
        assertTrue(YtSubs.load(ctx).isEmpty())
    }

    @Test fun theSubscriptionsFeedTakesTurnsBetweenChannels() {
        val a = listOf(v("a1"), v("a2"), v("a3")); val b = listOf(v("b1")); val c = listOf(v("c1"), v("a1"))
        assertEquals(listOf("a1", "b1", "c1", "a2", "a3"), YtSubs.mergeFeed(listOf(a, b, c)).map { it.id })
    }

    @Test fun playlistsAddRemoveRenameDeleteAndUndo() {
        val p = YtPlaylists.create(ctx, "  Watch later  ", v("x")); assertNotNull(p); p!!
        assertNull("a blank name is refused", YtPlaylists.create(ctx, "   "))
        assertEquals("Watch later", p.name)
        assertTrue(YtPlaylists.toggle(ctx, p.id, v("y")))
        assertFalse("tapping it again takes it out", YtPlaylists.toggle(ctx, p.id, v("x")))
        assertTrue(YtPlaylists.toggle(ctx, p.id, v("x")))
        YtPlaylists.rename(ctx, p.id, "Later")
        reload()
        val back = YtPlaylists.load(ctx).single()
        assertEquals("Later", back.name)
        assertEquals("kept in the order added", listOf("y", "x"), back.items.map { it.id })
        assertEquals(ch, back.items.first().channelUrl)
        val gone = YtPlaylists.delete(ctx, p.id)!!
        assertTrue(YtPlaylists.load(ctx).isEmpty())
        YtPlaylists.restore(ctx, gone.first, gone.second)
        assertEquals(listOf("y", "x"), YtPlaylists.load(ctx).single().items.map { it.id })
    }

    @Test fun eachProfileHasItsOwnChannelsAndPlaylists() {
        YtSubs.toggle(ctx, ch, "Chan", null)
        YtPlaylists.create(ctx, "Mine", v("x"))
        val kid = Profiles.add(ctx, "Kid", AccentTone.entries.first())
        assertTrue(Profiles.select(ctx, kid.id))
        reload()
        assertTrue(YtSubs.load(ctx).isEmpty())
        assertTrue(YtPlaylists.load(ctx).isEmpty())
        assertTrue(Profiles.select(ctx, Profiles.DEFAULT))
        reload()
        assertEquals(1, YtSubs.load(ctx).size)
        assertEquals("Mine", YtPlaylists.load(ctx).single().name)
        assertTrue("yt_library" in Profiles.SCOPED_PREFS)
    }

    @Test fun aPlaylistPlaysInItsOwnOrder() {
        val list = listOf(v("1"), v("2"), v("3"))
        val related = listOf(v("r"))
        val q = YtWatch.queueFor(v("2"), "Mine" to list, null)!!
        val s = YtWatch.State(v("2"), related = related, queue = q.second, queueName = q.first)
        assertEquals("3", ytUpNext(s)?.id)
        assertEquals("the queue stays while its videos play", q, YtWatch.queueFor(v("3"), null, s))
        assertEquals("after the last one, related as before", "r", ytUpNext(s.copy(item = v("3")))?.id)
        assertNull("a video outside the playlist leaves it", YtWatch.queueFor(v("9"), null, s))
        assertEquals("r", ytUpNext(YtWatch.State(v("9"), related = related)) ?.id)
    }

    @Test fun subscribeButtonAndPlaylistPage() {
        YtPlaylists.create(ctx, "Mine", v("x"))
        YtPlaylists.load(ctx).single().let { YtPlaylists.toggle(ctx, it.id, v("y")) }
        var played: Pair<String, List<String>>? = null
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                YtSubscribeButton(ch, "Chan", null)
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                    YtPlaylistsPane(onPlay = { item, all -> played = item.id to all.map { it.id } })
                }
            }
        }
        compose.onAllNodesWithText("Subscribe").assertCountEquals(1)
        compose.onAllNodesWithText("Subscribe")[0].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Subscribed").assertCountEquals(1)
        assertTrue(YtSubs.isSubscribed(ctx, ch))
        compose.onAllNodesWithTag("youtube_playlist_0")[0].performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag("youtube_playlist_play_all")[0].performClick()
        assertEquals("x" to listOf("x", "y"), played)
        compose.onAllNodesWithTag("youtube_playlist_remove_0")[0].performClick()
        compose.waitForIdle()
        assertEquals(listOf("y"), YtPlaylists.load(ctx).single().items.map { it.id })
    }
}
