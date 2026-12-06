/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_YTWATCH_HOT_1 = Regex("(?i)<br\\s*/?>")
private val RX_YTWATCH_HOT_2 = Regex("<[^>]+>")

/**
 * State of the YouTube watch page (player on top, details + "Up next" below, like the YouTube
 * app). Opens instantly from the tapped [YtItem] (so the page shows a skeleton right away), then
 * fills in channel, views, likes, description and related videos from NewPipe's StreamInfo —
 * the same cached info the stream resolver uses, so nothing is fetched twice.
 */
object YtWatch {
    private const val TAG = "YtWatch"

    data class Info(
        val title: String,
        val channel: String,
        val channelUrl: String?,
        val channelAvatar: String?,
        val subscribers: Long,
        val views: Long,
        val likes: Long,
        val uploaded: String?,
        val description: String,
        val tags: List<String>,
        val category: String?,
    )

    data class State(
        val item: YtItem,
        val info: Info? = null,
        val related: List<YtItem> = emptyList(),
        val loading: Boolean = true,
        /** The stream itself is still being resolved (player not open yet). */
        val resolving: Boolean = true,
        val error: String? = null,
        /** r36 B7 (#74-7): the user's playlist this video was started from (plays in that order); empty otherwise. */
        val queue: List<YtItem> = emptyList(),
        val queueName: String = "",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()
    private var job: Job? = null

    @Volatile private var armed: Pair<String, List<YtItem>>? = null

    /** r36 B7: the next [open] of a video in [items] plays through them in order (a playlist's Play / Play all). */
    fun playFrom(name: String, items: List<YtItem>) { armed = name to items }

    /** r36 B7: the queue [item] plays in: the armed playlist, or the current one while the video is still in it. Pure. */
    internal fun queueFor(item: YtItem, armed: Pair<String, List<YtItem>>?, cur: State?): Pair<String, List<YtItem>>? =
        armed?.takeIf { a -> a.second.any { it.id == item.id } }
            ?: cur?.takeIf { c -> c.queue.any { it.id == item.id } }?.let { it.queueName to it.queue }

    fun open(context: Context, item: YtItem) {
        val app = context.applicationContext
        job?.cancel()
        val q = queueFor(item, armed, _state.value)
        armed = null
        _state.value = State(item, queue = q?.second.orEmpty(), queueName = q?.first.orEmpty())
        job = scope.launch {
            val info = runCatching { YouTube.info(app, item.id) }.onFailure { Log.w(TAG, "info ${item.id}", it) }.getOrNull()
            if (_state.value?.item?.id != item.id) return@launch
            val mapped = info?.let { i ->
                Info(
                    title = i.name ?: item.title,
                    channel = i.uploaderName ?: item.channel,
                    channelUrl = i.uploaderUrl ?: item.channelUrl,
                    channelAvatar = YouTube.bestImage(i.uploaderAvatars) ?: item.channelAvatar,
                    subscribers = i.uploaderSubscriberCount,
                    views = i.viewCount,
                    likes = i.likeCount,
                    uploaded = i.textualUploadDate ?: item.uploaded,
                    description = runCatching { i.description?.content.orEmpty() }.getOrDefault("").let(::stripHtml),
                    tags = runCatching { i.tags.orEmpty() }.getOrDefault(emptyList()).take(12),
                    category = i.category?.takeIf { it.isNotBlank() },
                )
            }
            mapped?.let { YtHistory.learnChannel(app, item.id, it.channelUrl, it.channelAvatar) }
            val related = runCatching { YouTube.related(app, item.id, item.music) }.getOrDefault(emptyList()).filter { it.id != item.id }
            _state.value = _state.value?.takeIf { it.item.id == item.id }?.copy(info = mapped, related = related, loading = false)
        }
    }

    fun onResolved(id: String) { _state.value = _state.value?.takeIf { it.item.id == id }?.copy(resolving = false, error = null) }

    fun onFailed(id: String, message: String) { _state.value = _state.value?.takeIf { it.item.id == id }?.copy(resolving = false, error = message) }

    fun end() { job?.cancel(); job = null; _state.value = null }

    internal fun stripHtml(s: String): String =
        s.replace(RX_YTWATCH_HOT_1, "\n").replace(RX_YTWATCH_HOT_2, "")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()
}

/** r34 item 26: the video Autoplay next plays when [s]'s video ends: the first related one that isn't live or a Short. Pure. */
fun ytUpNext(s: YtWatch.State?): YtItem? =
    // r36 B7: inside a playlist the next video is the playlist's next one; after its last, related as before.
    s?.queue?.let { q -> q.getOrNull(q.indexOfFirst { it.id == s.item.id } + 1)?.takeIf { q.any { it.id == s.item.id } } } ?: s?.related?.firstOrNull { it.id != s.item.id && !it.live && !it.vertical } ?: s?.related?.firstOrNull { it.id != s.item.id }
