package com.maik.app.data

import com.maik.app.Fix
import com.maik.app.Stage

/** What the screen should do after a download event, besides changing its stage. */
enum class Effect { None, LoadTarget, OpenChat }

/**
 * How a finished or failed download changes what the screen shows.
 *
 * Pure so it can be tested: an event for one model must never knock over a chat that
 * is happily using another.
 */
fun reduceDownload(stage: Stage, targetId: String, event: Download, onSetup: Boolean): Pair<Stage, Effect> =
    when (event) {
        is Download.Progress -> stage to Effect.None

        is Download.Done -> when {
            // Someone watching the download wants to use it, not read that it finished:
            // straight into a chat, which shows the model loading.
            event.modelId == targetId -> stage to (if (onSetup) Effect.OpenChat else Effect.LoadTarget)
            // The screen was showing a download that turned out to be someone else's.
            stage is Stage.Downloading -> stage to Effect.LoadTarget
            else -> stage to Effect.None
        }

        is Download.Failed -> when {
            event.modelId != targetId -> stage to Effect.None
            event.cancelled -> Stage.NeedsModel to Effect.None
            else -> Stage.Broken(event.reason, "", Fix.RESUME_DOWNLOAD) to Effect.None
        }
    }

/**
 * Estimates the time left from a smoothed recent byte rate.
 *
 * Phone connections stall and burst, so the raw rate between two ticks jumps around
 * and a countdown built on it would too. A moving average settles that, and nothing
 * is shown until it has had a few seconds to settle: a wrong number is worse than none.
 */
class DownloadEta(
    private val smoothing: Double = 0.15,
    private val settleMillis: Long = 6_000,
) {
    private var firstAt = -1L
    private var lastAt = -1L
    private var lastBytes = -1L
    private var rate = 0.0 // bytes per millisecond

    fun add(bytes: Long, atMillis: Long) {
        // A restart or a resume from an earlier point: the old rate means nothing now.
        if (lastBytes < 0 || bytes < lastBytes) {
            reset(bytes, atMillis)
            return
        }
        val dt = atMillis - lastAt
        if (dt <= 0) return
        val sample = (bytes - lastBytes).toDouble() / dt
        rate = if (rate == 0.0) sample else rate + smoothing * (sample - rate)
        lastAt = atMillis
        lastBytes = bytes
    }

    /** Seconds left, or null while the estimate is not yet worth showing. */
    fun secondsLeft(total: Long): Long? {
        if (firstAt < 0 || lastAt - firstAt < settleMillis || rate <= 0.0) return null
        val left = (total - lastBytes).coerceAtLeast(0)
        return (left / rate / 1000).toLong()
    }

    /** Forget everything, e.g. after a pause: time spent stopped is not a slow rate. */
    fun clear() {
        firstAt = -1
        lastAt = -1
        lastBytes = -1
        rate = 0.0
    }

    private fun reset(bytes: Long, atMillis: Long) {
        firstAt = atMillis
        lastAt = atMillis
        lastBytes = bytes
        rate = 0.0
    }
}
