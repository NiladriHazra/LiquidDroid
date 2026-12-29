package dev.liquiddroid.launcher

import android.media.session.PlaybackState
import kotlin.math.roundToLong

/** Immutable transport snapshot. Durations and timestamps are milliseconds, never wall-clock time. */
internal data class Transport(
    val status: Int = PlaybackState.STATE_NONE,
    val actions: Long = 0,
    val position: Long = -1,
    val duration: Long = -1,
    val updated: Long = 0,
    val speed: Float = 0f
) {
    val playing get() = status == PlaybackState.STATE_PLAYING || status == PlaybackState.STATE_FAST_FORWARDING ||
        status == PlaybackState.STATE_REWINDING
    val loading get() = status == PlaybackState.STATE_BUFFERING || status == PlaybackState.STATE_CONNECTING ||
        status == PlaybackState.STATE_SKIPPING_TO_NEXT || status == PlaybackState.STATE_SKIPPING_TO_PREVIOUS ||
        status == PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM
    val failed get() = status == PlaybackState.STATE_ERROR
    val stopped get() = status == PlaybackState.STATE_STOPPED || status == PlaybackState.STATE_NONE
    val rank get() = when {
        playing -> 4
        loading -> 3
        status == PlaybackState.STATE_PAUSED -> 2
        failed -> 1
        else -> 0
    }
    val pause get() = playing || (loading && supports(PlaybackState.ACTION_PAUSE))
    val toggleEnabled get() = supports(PlaybackState.ACTION_PLAY_PAUSE) ||
        supports(if (pause) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY)
    val canSeek get() = duration > 0 && !failed && !stopped && !loading && supports(PlaybackState.ACTION_SEEK_TO)
    fun supports(action: Long) = actions and action != 0L

    fun at(elapsed: Long): Long? {
        if (stopped) return 0
        if (position < 0) return null
        val advance = if (playing && updated > 0 && speed.isFinite())
            ((elapsed - updated).coerceAtLeast(0) * speed.toDouble()).roundToLong() else 0L
        return (position + advance).coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
    }
}

internal fun timelineLabel(ms: Long?): String {
    if (ms == null || ms < 0) return "–:––"
    val seconds = ms / 1000
    val minutes = seconds / 60
    val prefix = if (minutes < 60) minutes.toString() else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
    return "$prefix:${(seconds % 60).toString().padStart(2, '0')}"
}
