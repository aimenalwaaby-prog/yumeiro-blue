/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube.music

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource

/**
 * r34 item 10: YouTube Music songs stopped with a bare "Playback error" whenever loading hiccuped: the stream link
 * expired mid-song, the network dropped for a moment, or YouTube's page answered oddly once. One failure ended the
 * queue. Now, for `mtyt:` songs only, on the process-wide player (so it also works with the app in the background):
 * first a fresh link and resume at the same spot; if that song fails again, the next song plays and a short message
 * says which one was skipped; at the end of the queue it stops with a reason a person can act on.
 */
object YmRecovery {
    enum class Step { REFRESH, SKIP, STOP }

    /** Pure: what to do after an error on a song that already failed [failures] times since it last played. */
    fun decide(youTube: Boolean, failures: Int, hasNext: Boolean): Step = when {
        !youTube -> Step.STOP
        failures == 0 -> Step.REFRESH
        hasNext -> Step.SKIP
        else -> Step.STOP
    }

    /** Pure: the reason shown when a song can't be played (from the error text YouTube / the player gave). */
    enum class Reason { BOT_WALL, UNAVAILABLE, AGE, NETWORK, OTHER }

    fun reasonOf(message: String?, code: Int): Reason {
        val m = message.orEmpty().lowercase()
        return when {
            "age" in m && ("restrict" in m || "confirm your age" in m || "inappropriate" in m) -> Reason.AGE
            "not a bot" in m || "sign in to confirm" in m || "reloaded" in m -> Reason.BOT_WALL
            "unavailable" in m || "private" in m || "removed" in m || "not available" in m || "no audio stream" in m -> Reason.UNAVAILABLE
            code in 2000..2999 -> Reason.NETWORK
            else -> Reason.OTHER
        }
    }

    fun reasonText(r: Reason): String = when (r) {
        Reason.BOT_WALL -> tr(R.string.ym_err_bot, "YouTube asked to confirm you're not a bot. Try again later or sign in to YouTube in Settings.")
        Reason.UNAVAILABLE -> tr(R.string.ym_err_unavailable, "This song isn't available on YouTube Music.")
        Reason.AGE -> tr(R.string.ym_err_age, "This song is age-restricted. Sign in to YouTube in Settings to play it.")
        Reason.NETWORK -> tr(R.string.ym_err_network, "Couldn't reach YouTube. Check your connection.")
        Reason.OTHER -> tr(R.string.ym_err_other, "This song couldn't be played.")
    }

    @Volatile private var recoveringUntil = 0L

    /** True while a recovery is running, so the now-playing screen doesn't flash an error it is already fixing. */
    fun isRecovering(): Boolean = System.currentTimeMillis() < recoveringUntil

    /** The full message for a final failure, with the cause underneath (null: not a YouTube song). */
    fun finalMessage(player: Player, error: PlaybackException): String? {
        YouTubeAudioDataSource.videoIdOf(player.currentMediaItem?.localConfiguration?.uri) ?: return null
        return reasonText(reasonOf(causeText(error), error.errorCode))
    }

    private fun causeText(e: Throwable): String = generateSequence(e) { it.cause }.take(6).mapNotNull { it.message }.joinToString(" | ")

    /** Attach once to the process player (PlaybackService.getOrCreatePlayer). */
    fun attach(context: Context, player: ExoPlayer) {
        val app = context.applicationContext
        val failures = HashMap<String, Int>()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) return
                YouTubeAudioDataSource.videoIdOf(player.currentMediaItem?.localConfiguration?.uri)?.let { failures.remove(it) }
                recoveringUntil = 0L
            }

            override fun onPlayerError(error: PlaybackException) {
                val id = YouTubeAudioDataSource.videoIdOf(player.currentMediaItem?.localConfiguration?.uri)
                val n = id?.let { failures[it] } ?: 0
                when (decide(id != null, n, player.hasNextMediaItem())) {
                    Step.REFRESH -> {
                        failures[id!!] = 1
                        recoveringUntil = System.currentTimeMillis() + 15_000L
                        YouTube.invalidate(id)
                        val at = player.currentPosition.coerceAtLeast(0L)
                        player.seekTo(player.currentMediaItemIndex, at)
                        player.prepare()
                        player.playWhenReady = true
                    }
                    Step.SKIP -> {
                        failures[id!!] = n + 1
                        recoveringUntil = System.currentTimeMillis() + 15_000L
                        val title = player.mediaMetadata.title?.toString().orEmpty()
                        val why = reasonText(reasonOf(causeText(error), error.errorCode))
                        dev.asfakul.yumeiro.ui.components.AppMessages.info(app, if (title.isNotBlank()) tr(R.string.ym_skipped, "Skipped \"%1\$s\": %2\$s", title, why) else why)
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.playWhenReady = true
                    }
                    Step.STOP -> recoveringUntil = 0L
                }
            }
        })
    }
}
