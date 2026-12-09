/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * R15 (ADR-006 step 3b): the two "this source is dead" clocks, as pure state machines fed once a
 * second. They used to be loops written inline in the player composable, which could not be tested
 * and kept their counters in local variables.
 *
 * [StartWatch]: a source that never shows a picture. It gives up after [minWaitMs] of trying if
 * nothing new was downloaded for [stallMs], and always after [maxWaitMs]. Paused or resolving time
 * does not count.
 *
 * [StallWatch]: a source that started but then buffers forever (dead CDN, token expired mid-file).
 * It fires after [stuckMs] of buffering with the buffer not growing, only while online.
 */
class StartWatch(
    private val minWaitMs: Long = 12_000L,
    private val stallMs: Long = 10_000L,
    private val maxWaitMs: Long = 45_000L,
    private val tickMs: Long = 1_000L,
) {
    enum class Verdict { WAIT, STARTED, GIVE_UP }

    var waitedMs = 0L; private set
    private var stalledMs = 0L
    private var lastBuffered = -1L
    private var done = false

    fun tick(firstFrame: Boolean, failed: Boolean, counting: Boolean, bufferedMs: Long): Verdict {
        if (done) return Verdict.STARTED
        if (firstFrame || failed) { done = true; return Verdict.STARTED }
        if (!counting) return Verdict.WAIT
        waitedMs += tickMs
        if (bufferedMs > lastBuffered) { stalledMs = 0L; lastBuffered = bufferedMs } else stalledMs += tickMs
        if (waitedMs >= maxWaitMs || (waitedMs >= minWaitMs && stalledMs >= stallMs)) { done = true; return Verdict.GIVE_UP }
        return Verdict.WAIT
    }

    companion object {
        /**
         * R35 item 6 (pure): what counts as "still coming" before the first frame. The app's own loopback stream
         * (Telegram with an account) also counts bytes it handed out ([servedBytes]): a moov-at-end file has no
         * buffered time until its index arrived, and the watch reopened it while TDLib was still sending.
         */
        fun progress(bufferedMs: Long, servedBytes: Long, loopback: Boolean): Long =
            if (loopback) bufferedMs + servedBytes / 16_384 else bufferedMs

        /** A loopback start may take longer while bytes arrive; it is only reopened when nothing comes at all. */
        fun forStream(loopback: Boolean) = if (loopback) StartWatch(maxWaitMs = 120_000L) else StartWatch()
    }
}

class StallWatch(
    private val stuckMs: Long = 25_000L,
    private val growthMs: Long = 500L,
    private val tickMs: Long = 1_000L,
) {
    private var stuck = 0L
    private var lastBuffered = -1L

    /** True when the source should be abandoned (the counter starts over afterwards). [stuckNowMs]: r46 Q3 opening limit. */
    fun tick(buffering: Boolean, firstFrame: Boolean, online: Boolean, bufferedPositionMs: Long, stuckNowMs: Long = stuckMs): Boolean {
        if (!buffering || !firstFrame || !online) { stuck = 0L; lastBuffered = -1L; return false }
        if (bufferedPositionMs > lastBuffered + growthMs) { lastBuffered = bufferedPositionMs; stuck = 0L; return false }
        stuck += tickMs
        if (stuck >= stuckNowMs) { stuck = 0L; return true }
        return false
    }
}

/**
 * r46 Q3 (owner: "on opening a stream it gets stuck on a frame and never plays; the user must close the player and play
 * it again"). An extension source showed its first frame, then its connection went silent: [StallWatch] waited 25 s,
 * then only tried the next source, and when there was none nothing happened at all. Closing and playing again worked
 * because that opens a new connection. Media3's own stuck detector waits 10 minutes; CloudStream (CS3IPlayer) and
 * Aniyomi (mpv, paused-for-cache) only show the loading spinner and leave it to the user (behaviour read, nothing copied).
 *
 * The ladder, each step once per frozen spell (10 s of real playback afterwards clears it):
 *  1. [Step.REOPEN] the same source on a new connection at the same place, after [OPENING_STUCK_MS] in the first
 *     [OPENING_PLAYED_MS] of playback (later: the usual 25 s);
 *  2. [Step.NEXT_SOURCE] the next source;
 *  3. [Step.GIVE_UP] no next source: the one error card with Retry, never a silent frozen frame.
 */
object StallLadder {
    enum class Step { REOPEN, NEXT_SOURCE, GIVE_UP }

    const val OPENING_STUCK_MS = 8_000L
    const val OPENING_PLAYED_MS = 10_000L
    const val LATER_STUCK_MS = 25_000L
    const val RECOVERED_AFTER_S = 10

    /** Pure: how long a stall may last after [playedMs] of real playback of this source. */
    fun stuckMs(playedMs: Long): Long = if (playedMs < OPENING_PLAYED_MS) OPENING_STUCK_MS else LATER_STUCK_MS

    /** Pure: the next step; [nextSourceFailed] = the hand-over found no other source. */
    fun next(done: List<Step>, nextSourceFailed: Boolean = false): Step = when {
        Step.REOPEN !in done -> Step.REOPEN
        Step.NEXT_SOURCE !in done && !nextSourceFailed -> Step.NEXT_SOURCE
        else -> Step.GIVE_UP
    }
}

/**
 * R28-05: what the player tries, in order, when a single link (Telegram, a shared or opened link — nothing to fail
 * over to) shows no picture in time. It rotates the player type instead of waiting forever on
 * "Reading video details…": reopen the same link once (a cold Telegram start often only needed that), then the
 * software decoder (Auto only), then offer another installed player. Pure and unit-tested.
 */
object StartRotation {
    enum class Step { REOPEN, SOFTWARE_DECODER, OTHER_PLAYER, GIVE_UP }

    fun next(done: List<Step>, autoDecoder: Boolean, softwareAlready: Boolean, externalPlayerInstalled: Boolean): Step {
        val ladder = buildList {
            add(Step.REOPEN)
            if (autoDecoder && !softwareAlready) add(Step.SOFTWARE_DECODER)
            if (externalPlayerInstalled) add(Step.OTHER_PLAYER)
        }
        return ladder.firstOrNull { it !in done } ?: Step.GIVE_UP
    }
}

/**
 * r41 item 58: a single network link (a website's video, a pasted or shared link) that played and then stops on one
 * frame while the buffer never grows. Extension sources have [StallWatch] + the next source; a single link had no
 * watch at all after its first frame, so the picture sat frozen until the user closed the player.
 *
 * The ladder, each step once per frozen spell (real playback afterwards clears it):
 *  1. [Step.HEADERS] reopen with the next header variant ([dev.asfakul.yumeiro.online.AccessLadder]: Origin /
 *     Sec-Fetch, the site as Referer, another agent), at most [MAX_HEADER_TRIES] times;
 *  2. [Step.FRESH_LINK] a fresh link from the page the video came from (expired token), when there is a page;
 *  3. [Step.REOPEN] rebuild the player on the same link;
 *  4. [Step.GIVE_UP] the one error card (retry / play in another app).
 */
object SingleStallLadder {
    enum class Step { HEADERS, FRESH_LINK, REOPEN, GIVE_UP }

    const val MAX_HEADER_TRIES = 2
    /** A website link is given less time than an extension source (12 s vs 25 s): there is nothing else to wait for. */
    const val STUCK_MS = 12_000L
    /** Seconds of real playback after which the ladder starts over. */
    const val RECOVERED_AFTER_S = 10

    fun next(done: List<Step>, headerVariant: Boolean, refreshable: Boolean): Step = when {
        headerVariant && done.count { it == Step.HEADERS } < MAX_HEADER_TRIES && Step.FRESH_LINK !in done && Step.REOPEN !in done -> Step.HEADERS
        refreshable && Step.FRESH_LINK !in done -> Step.FRESH_LINK
        Step.REOPEN !in done -> Step.REOPEN
        else -> Step.GIVE_UP
    }
}
