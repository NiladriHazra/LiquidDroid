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
        val advance = if (playing && updated > 0 && elapsed > updated && speed.isFinite())
            ((elapsed - updated) * speed.toDouble()).roundToLong() else 0L
        val end = if (duration > 0) duration else Long.MAX_VALUE
        // A media provider can send an implausibly large position or speed.
        // Clamp before adding to avoid wrapping from the end back to zero.
        return position + advance.coerceIn(-position, end - position)
    }

    fun movingAt(elapsed: Long): Boolean {
        if (!playing || updated <= 0 || !speed.isFinite() || speed == 0f) return false
        val here = at(elapsed) ?: return false
        return if (speed < 0f) here > 0 else here < if (duration > 0) duration else Long.MAX_VALUE
    }
}

internal fun timelineLabel(ms: Long?): String {
    if (ms == null || ms < 0) return "–:––"
    val seconds = ms / 1000
    val minutes = seconds / 60
    val prefix = if (minutes < 60) minutes.toString() else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
    return "$prefix:${(seconds % 60).toString().padStart(2, '0')}"
}

/** A drag previews many positions. Only a released drag may send its last one.
 * The slider also delivers tap, keyboard and accessibility changes without a drag. */
internal class SeekGesture {
    var dragging = false
        private set
    private var position: Float? = null
    private var released = false

    fun begin() {
        dragging = true
        position = null
        released = false
    }

    fun preview(fraction: Float) {
        if (dragging && fraction.isFinite()) position = fraction.coerceIn(0f, 1f)
    }

    fun pointerUp() {
        if (dragging) released = true
    }

    fun finish(): Float? {
        val target = if (released) position else null
        dragging = false
        position = null
        released = false
        return target
    }
}
