/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import android.content.Context
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.stream.StreamAudio
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * R28 item 23: public subreddit feeds, read from Reddit's public listing JSON (`/r/<name>/<sort>.json`), no account.
 *
 * Strict feeds: a page only ever shows posts of the subreddit that was asked for. Anything else in a listing
 * (promoted posts, ads, posts whose `subreddit` is another community) is dropped, and the same post never appears
 * twice across pages or after a refresh. Yumeiro adds nothing of its own to the feed.
 *
 * Clips: Reddit serves a clip's picture and sound as separate files. Yumeiro plays the clip's own adaptive stream
 * (HLS, falling back to DASH), which carries both tracks on one clock; or, when the person chooses "direct file" or the
 * post has no manifest, the video file with its audio file merged at playback by the player ([StreamRequest.audioTracks]).
 * GIF clips (Reddit converts them to silent MP4) get no audio track.
 */
object RedditFeed {
    private val redditHost = Regex("""(?i)^(?:https?://)?(?:(?:www|old|new|m|np)\.)?reddit\.com""")
    private val subName = Regex("^[A-Za-z0-9][A-Za-z0-9_]{1,20}$")
    private val ytId = Regex("^[A-Za-z0-9_-]{11}$")
    const val SITE = "https://www.reddit.com"
    /** Tests point this at a local server. */
    @Volatile var base: String = SITE
    const val PAGE_SIZE = 25
    const val GROUP = "Reddit"
    private const val MAX_BODY = 4L * 1024 * 1024
    /** Reddit asks API clients for a descriptive agent. */
    const val UA = "android:dev.asfakul.yumeiro:2 (by /u/officialyumeiro)"

    enum class Sort(val path: String) { HOT("hot"), NEW("new"), TOP("top"), RISING("rising") }
    enum class Range(val q: String) { HOUR("hour"), DAY("day"), WEEK("week"), MONTH("month"), YEAR("year"), ALL("all") }

    sealed interface Media {
        /** A video clip. [hls] / [dash] carry picture and sound together; [file] is picture only, [audio] its sound. */
        data class Clip(
            val hls: String?, val dash: String?, val file: String?, val audio: List<String>,
            val hasAudio: Boolean, val gif: Boolean, val width: Int, val height: Int, val durationS: Int,
        ) : Media
        data class Image(val url: String, val width: Int, val height: Int, val animated: Boolean = false) : Media
        data class Gallery(val images: List<Image>) : Media
        /** A link to another site; [youtubeId] when it is a YouTube video Yumeiro can play. */
        data class Link(val url: String, val domain: String, val youtubeId: String?) : Media
        data object Text : Media
        /** Something Yumeiro can't show (a poll, a removed crosspost...); the post still opens on Reddit. */
        data class Unsupported(val what: String) : Media
    }

    data class Post(
        val id: String, val title: String, val author: String, val subreddit: String, val permalink: String,
        val score: Int, val comments: Int, val createdUtc: Long, val nsfw: Boolean, val spoiler: Boolean,
        val pinned: Boolean, val selftext: String, val thumb: String?, val media: Media,
    ) {
        val pageUrl: String get() = SITE + permalink
    }

    data class Page(val posts: List<Post>, val after: String?, val dropped: Int)

    class Refused(val code: Int) : Exception("Reddit answered $code")

    /** Subreddit names as typed: "r/Anime", "/r/anime/", "https://www.reddit.com/r/anime/hot" → "anime"; null when not a name. */
    fun nameOf(input: String): String? {
        var s = input.trim()
        redditHost.find(s)?.let { s = s.substring(it.range.last + 1) }
        s = s.trim('/').removePrefix("r/").removePrefix("R/").substringBefore('/').substringBefore('?')
        return s.takeIf { subName.matches(it) }
    }

    fun listingUrl(sub: String, sort: Sort, range: Range, after: String?, limit: Int = PAGE_SIZE): String = buildString {
        append(base.trimEnd('/')).append("/r/").append(sub).append('/').append(sort.path).append(".json?raw_json=1&limit=").append(limit)
        if (sort == Sort.TOP) append("&t=").append(range.q)
        if (!after.isNullOrBlank()) append("&after=").append(after)
    }

    // region parsing (pure)

    /**
     * One listing page for [sub]. [seen] are the ids already on screen (another page or before a refresh): they are
     * not repeated. Posts of another subreddit, promoted posts and ads are dropped ([Page.dropped] counts them).
     */
    fun parse(body: String, sub: String, seen: Set<String> = emptySet(), showPinned: Boolean = true, adultOk: Boolean = false): Page {
        val root = JSONObject(body)
        val data = root.optJSONObject("data") ?: return Page(emptyList(), null, 0)
        val children = data.optJSONArray("children") ?: JSONArray()
        val out = ArrayList<Post>()
        val ids = HashSet(seen)
        var dropped = 0
        for (i in 0 until children.length()) {
            val c = children.optJSONObject(i) ?: continue
            if (c.optString("kind") != "t3") { dropped++; continue }
            val d = c.optJSONObject("data") ?: continue
            val id = d.optString("id")
            if (id.isBlank()) continue
            if (!d.optString("subreddit").equals(sub, ignoreCase = true) || d.optBoolean("promoted") ||
                d.optBoolean("is_created_from_ads_ui") || d.has("promoted_by") && !d.isNull("promoted_by")) { dropped++; continue }
            if (!ids.add(id)) continue
            val pinned = d.optBoolean("stickied") || d.optBoolean("pinned")
            if (pinned && !showPinned) continue
            val nsfw = d.optBoolean("over_18")
            if (nsfw && !adultOk) continue
            out += Post(
                id = id, title = d.optString("title"), author = d.optString("author"), subreddit = d.optString("subreddit"),
                permalink = d.optString("permalink"), score = d.optInt("score"), comments = d.optInt("num_comments"),
                createdUtc = d.optDouble("created_utc", 0.0).toLong(), nsfw = nsfw, spoiler = d.optBoolean("spoiler"),
                pinned = pinned, selftext = d.optString("selftext").take(600), thumb = thumbOf(d), media = mediaOf(d),
            )
        }
        val after = data.optString("after").takeIf { it.isNotBlank() && it != "null" }
        return Page(out, after, dropped)
    }

    private fun JSONObject.str(k: String): String? = optString(k).takeIf { has(k) && !isNull(k) && it.isNotBlank() }

    private fun thumbOf(d: JSONObject): String? {
        val img = d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)
        val res = img?.optJSONArray("resolutions")
        // A small preview (about 640 px) keeps the feed light; the full source only when there is nothing smaller.
        if (res != null && res.length() > 0) {
            var best: String? = null
            for (i in 0 until res.length()) {
                val r = res.optJSONObject(i) ?: continue
                if (best == null || r.optInt("width") <= 640) best = r.str("url")
            }
            if (best != null) return best
        }
        img?.optJSONObject("source")?.str("url")?.let { return it }
        return d.str("thumbnail")?.takeIf { it.startsWith("http") }
    }

    fun mediaOf(d0: JSONObject): Media {
        // A crosspost carries its media in the original post.
        val d = d0.optJSONArray("crosspost_parent_list")?.optJSONObject(0)?.takeIf { d0.optJSONObject("secure_media") == null && d0.optJSONObject("media") == null && !d0.optBoolean("is_gallery") } ?: d0
        val rv = (d.optJSONObject("secure_media") ?: d.optJSONObject("media"))?.optJSONObject("reddit_video")
        if (rv != null) return clipOf(rv, gif = rv.optBoolean("is_gif"))
        if (d.optBoolean("is_gallery")) {
            val meta = d.optJSONObject("media_metadata")
            val items = d.optJSONObject("gallery_data")?.optJSONArray("items")
            val imgs = ArrayList<Media.Image>()
            if (meta != null && items != null) for (i in 0 until items.length()) {
                val mid = items.optJSONObject(i)?.optString("media_id") ?: continue
                val m = meta.optJSONObject(mid) ?: continue
                if (m.optString("status") != "valid") continue
                val s = m.optJSONObject("s") ?: continue
                val u = s.str("u") ?: s.str("gif") ?: continue
                imgs += Media.Image(u, s.optInt("x"), s.optInt("y"), animated = s.has("gif"))
            }
            return if (imgs.isEmpty()) Media.Unsupported("gallery") else Media.Gallery(imgs)
        }
        // An image or GIF link Reddit made an MP4 preview of plays as a silent clip.
        d.optJSONObject("preview")?.optJSONObject("reddit_video_preview")?.let { return clipOf(it, gif = true) }
        val url = d.str("url_overridden_by_dest") ?: d.str("url").orEmpty()
        val hint = d.optString("post_hint")
        val path = url.substringBefore('?').lowercase(Locale.ROOT)
        if (hint == "image" || path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") || path.endsWith(".webp") || path.endsWith(".gif")) {
            val src = d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("source")
            return Media.Image(url, src?.optInt("width") ?: 0, src?.optInt("height") ?: 0, animated = path.endsWith(".gif"))
        }
        if (d.optBoolean("is_self")) return Media.Text
        if (d.has("poll_data")) return Media.Unsupported("poll")
        if (url.startsWith("http")) {
            val domain = d.optString("domain").ifBlank { runCatching { java.net.URI(url).host }.getOrNull().orEmpty() }
            if (domain.startsWith("v.redd.it")) return Media.Unsupported("removed clip")
            return Media.Link(url, domain, youtubeIdOf(url))
        }
        return Media.Unsupported("post")
    }

    private fun clipOf(rv: JSONObject, gif: Boolean): Media.Clip {
        val file = rv.str("fallback_url")
        val hasAudio = !gif && rv.optBoolean("has_audio", true)
        return Media.Clip(
            hls = rv.str("hls_url"), dash = rv.str("dash_url"), file = file,
            audio = if (hasAudio && file != null) audioCandidates(file) else emptyList(),
            hasAudio = hasAudio, gif = gif, width = rv.optInt("width"), height = rv.optInt("height"), durationS = rv.optInt("duration"),
        )
    }

    /**
     * Where a clip's sound lives next to its picture file (`.../DASH_720.mp4` → `.../DASH_AUDIO_128.mp4` and the
     * older names). Which one exists differs by upload age; [audioFor] asks the server.
     */
    fun audioCandidates(file: String): List<String> {
        val dir = file.substringBefore('?').substringBeforeLast('/', "")
        if (dir.isEmpty()) return emptyList()
        return listOf("DASH_AUDIO_128.mp4", "DASH_AUDIO_64.mp4", "DASH_audio.mp4", "audio").map { "$dir/$it" }
    }

    fun youtubeIdOf(url: String): String? {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return null
        val host = u.host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.removePrefix("m.") ?: return null
        val id = when (host) {
            "youtu.be" -> u.path?.trim('/')?.substringBefore('/')
            "youtube.com", "music.youtube.com" -> when {
                u.path == "/watch" -> u.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                u.path?.startsWith("/shorts/") == true -> u.path.removePrefix("/shorts/").substringBefore('/')
                else -> null
            }
            else -> null
        }
        return id?.takeIf { ytId.matches(it) }
    }

    /** The player request for a clip. [direct]: the person chose the file + separate audio over the adaptive stream. */
    fun requestFor(post: Post, clip: Media.Clip, direct: Boolean, audio: String?): StreamRequest? {
        val base = StreamRequest(url = "", title = post.title.take(120).ifBlank { "r/${post.subreddit}" }, referer = "$SITE/",
            userAgent = UA, pageUrl = post.pageUrl, logoUrl = post.thumb, group = GROUP)
        val manifest = !direct || clip.file == null
        return when {
            manifest && clip.hls != null -> base.copy(url = clip.hls, format = StreamFormat.HLS, formatFromSource = true)
            manifest && clip.dash != null -> base.copy(url = clip.dash, format = StreamFormat.DASH, formatFromSource = true)
            clip.file != null -> base.copy(url = clip.file, format = StreamFormat.PROGRESSIVE, formatFromSource = true,
                audioTracks = listOfNotNull(audio?.let { StreamAudio(it, "Original") }))
            else -> null
        }
    }

    // endregion

    // region network

    suspend fun page(context: Context, sub: String, sort: Sort, range: Range, after: String?, seen: Set<String>, showPinned: Boolean, adultOk: Boolean): Page =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(listingUrl(sub, sort, range, after)).header("User-Agent", UA).header("Accept", "application/json").build()
            NetworkClient.get(context).newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw Refused(r.code)
                val body = r.body.source().let { src -> src.request(MAX_BODY); src.buffer.clone().readUtf8() }
                parse(body, sub, seen, showPinned, adultOk)
            }
        }

    /** The first audio file that exists for [clip] (a small range request each), or null: the clip is then silent. */
    suspend fun audioFor(context: Context, clip: Media.Clip): String? = withContext(Dispatchers.IO) {
        if (!clip.hasAudio) return@withContext null
        for (u in clip.audio) {
            val ok = runCatching {
                NetworkClient.get(context).newCall(Request.Builder().url(u).header("User-Agent", UA).header("Range", "bytes=0-1").build())
                    .execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return@withContext u
        }
        null
    }

    // endregion
}
