/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import dev.asfakul.yumeiro.online.reddit.RedditFeed
import dev.asfakul.yumeiro.online.reddit.RedditFeed.Media
import dev.asfakul.yumeiro.stream.StreamFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** R28 item 23: strict subreddit pages, media kinds, and the clip request (picture and sound together). */
@RunWith(RobolectricTestRunner::class)
class R28RedditTest {
    private fun post(id: String, sub: String = "anime", extra: String = "") =
        """{"kind":"t3","data":{"id":"$id","title":"T $id","author":"a","subreddit":"$sub","permalink":"/r/$sub/comments/$id/x/","score":5,"num_comments":2,"created_utc":1.7E9$extra}}"""

    private fun listing(vararg posts: String, after: String? = "t3_next") =
        """{"kind":"Listing","data":{"after":${after?.let { "\"$it\"" } ?: "null"},"children":[${posts.joinToString(",")}]}}"""

    private val clip = ""","is_video":true,"secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/abc/DASH_720.mp4?source=fallback","hls_url":"https://v.redd.it/abc/HLSPlaylist.m3u8?a=1","dash_url":"https://v.redd.it/abc/DASHPlaylist.mpd?a=1","has_audio":true,"is_gif":false,"width":1280,"height":720,"duration":31}}"""

    @Test fun onlyTheAskedSubredditNoAdsNoRepeats() {
        val body = listing(
            post("a1"), post("x1", sub = "pics"), post("p1", extra = ""","promoted":true"""),
            post("ad1", extra = ""","is_created_from_ads_ui":true"""), post("a2"), post("a1"),
            """{"kind":"t1","data":{"id":"c1"}}""",
        )
        val pg = RedditFeed.parse(body, "Anime")
        assertEquals(listOf("a1", "a2"), pg.posts.map { it.id })
        assertEquals("other sub, promoted, ad, comment", 4, pg.dropped)
        assertEquals("t3_next", pg.after)
        val next = RedditFeed.parse(listing(post("a2"), post("a3"), after = null), "anime", seen = pg.posts.map { it.id }.toSet())
        assertEquals("a post already shown isn't repeated on the next page", listOf("a3"), next.posts.map { it.id })
        assertNull(next.after)
    }

    @Test fun pinnedAndAdultFollowSettings() {
        val body = listing(post("s1", extra = ""","stickied":true"""), post("n1", extra = ""","over_18":true"""), post("a1"))
        assertEquals(listOf("s1", "a1"), RedditFeed.parse(body, "anime").posts.map { it.id })
        assertEquals(listOf("a1"), RedditFeed.parse(body, "anime", showPinned = false).posts.map { it.id })
        assertEquals(listOf("s1", "n1", "a1"), RedditFeed.parse(body, "anime", adultOk = true).posts.map { it.id })
    }

    @Test fun mediaKinds() {
        val body = listing(
            post("v", extra = clip),
            post("g", extra = ""","preview":{"images":[{"source":{"url":"https://i.redd.it/x.gif","width":400,"height":300}}],"reddit_video_preview":{"fallback_url":"https://v.redd.it/g/DASH_480.mp4","hls_url":"https://v.redd.it/g/HLSPlaylist.m3u8","is_gif":true,"width":400,"height":300}}"""),
            post("i", extra = ""","post_hint":"image","url":"https://i.redd.it/pic.jpg","preview":{"images":[{"source":{"url":"https://preview.redd.it/pic.jpg?w=1","width":1000,"height":800},"resolutions":[{"url":"https://preview.redd.it/pic.jpg?width=320","width":320,"height":256},{"url":"https://preview.redd.it/pic.jpg?width=640","width":640,"height":512},{"url":"https://preview.redd.it/pic.jpg?width=960","width":960,"height":768}]}]}"""),
            post("gl", extra = ""","is_gallery":true,"gallery_data":{"items":[{"media_id":"m1"},{"media_id":"m2"}]},"media_metadata":{"m1":{"status":"valid","s":{"u":"https://preview.redd.it/m1.jpg","x":800,"y":600}},"m2":{"status":"valid","s":{"u":"https://preview.redd.it/m2.jpg","x":800,"y":600}}}"""),
            post("yt", extra = ""","url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3","domain":"youtube.com""""),
            post("ln", extra = ""","url":"https://example.com/news","domain":"example.com""""),
            post("t", extra = ""","is_self":true,"selftext":"hello""""),
            post("poll", extra = ""","is_self":false,"poll_data":{},"url":"""""),
            post("xp", extra = ""","crosspost_parent_list":[{"secure_media":{"reddit_video":{"fallback_url":"https://v.redd.it/o/DASH_360.mp4","hls_url":"https://v.redd.it/o/HLSPlaylist.m3u8","has_audio":false}}}]"""),
        )
        val m = RedditFeed.parse(body, "anime").posts.associate { it.id to it.media }
        val v = m["v"] as Media.Clip
        assertTrue(v.hasAudio && !v.gif)
        assertEquals("https://v.redd.it/abc/DASH_AUDIO_128.mp4", v.audio.first())
        val g = m["g"] as Media.Clip
        assertTrue("a GIF clip has no sound", g.gif && !g.hasAudio && g.audio.isEmpty())
        assertTrue(m["i"] is Media.Image)
        assertEquals(2, (m["gl"] as Media.Gallery).images.size)
        assertEquals("dQw4w9WgXcQ", (m["yt"] as Media.Link).youtubeId)
        assertNull((m["ln"] as Media.Link).youtubeId)
        assertEquals(Media.Text, m["t"])
        assertTrue(m["poll"] is Media.Unsupported)
        val xp = m["xp"] as Media.Clip
        assertTrue("a crosspost plays the original's clip", xp.hls == "https://v.redd.it/o/HLSPlaylist.m3u8" && !xp.hasAudio)
        assertEquals("feed previews stay small", "https://preview.redd.it/pic.jpg?width=640", RedditFeed.parse(body, "anime").posts.first { it.id == "i" }.thumb)
    }

    @Test fun clipRequestCarriesTheSound() {
        val p = RedditFeed.parse(listing(post("v", extra = clip)), "anime").posts.single()
        val c = p.media as Media.Clip
        val hls = RedditFeed.requestFor(p, c, direct = false, audio = null)!!
        assertEquals(StreamFormat.HLS, hls.format)
        assertEquals("https://v.redd.it/abc/HLSPlaylist.m3u8?a=1", hls.url)
        val direct = RedditFeed.requestFor(p, c, direct = true, audio = "https://v.redd.it/abc/DASH_AUDIO_128.mp4")!!
        assertEquals("https://v.redd.it/abc/DASH_720.mp4?source=fallback", direct.url)
        assertEquals(listOf("https://v.redd.it/abc/DASH_AUDIO_128.mp4"), direct.audioTracks.map { it.url })
        val noManifest = c.copy(hls = null, dash = null)
        assertEquals("no manifest → file + sound even with the adaptive setting", 1,
            RedditFeed.requestFor(p, noManifest, direct = false, audio = "https://v.redd.it/abc/DASH_audio.mp4")!!.audioTracks.size)
        assertEquals(StreamFormat.DASH, RedditFeed.requestFor(p, c.copy(hls = null), direct = false, audio = null)!!.format)
    }

    @Test fun namesAndUrls() {
        assertEquals("anime", RedditFeed.nameOf("r/anime"))
        assertEquals("AnimeClips", RedditFeed.nameOf("https://www.reddit.com/r/AnimeClips/top/?t=week"))
        assertEquals("manga", RedditFeed.nameOf(" /r/manga/ "))
        assertNull(RedditFeed.nameOf("not a name!"))
        assertNull(RedditFeed.nameOf(""))
        assertEquals("https://www.reddit.com/r/anime/top.json?raw_json=1&limit=25&t=week&after=t3_x",
            RedditFeed.listingUrl("anime", RedditFeed.Sort.TOP, RedditFeed.Range.WEEK, "t3_x"))
        assertEquals("https://www.reddit.com/r/anime/new.json?raw_json=1&limit=25",
            RedditFeed.listingUrl("anime", RedditFeed.Sort.NEW, RedditFeed.Range.WEEK, null))
    }
}
