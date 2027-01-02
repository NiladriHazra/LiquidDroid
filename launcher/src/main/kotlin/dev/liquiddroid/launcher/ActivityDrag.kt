package dev.liquiddroid.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Resolve from the release, including a coalesced final delta. A reversal
 * back to the origin or a cancellation cannot change the chosen event. */
internal enum class ActivityRelease { Next, Previous, Expand, Collapse, Restore }

internal fun activityRelease(horizontal: Boolean, delta: Float, cancelled: Boolean): ActivityRelease = when {
    cancelled || !delta.isFinite() || abs(delta) < 32f -> ActivityRelease.Restore
    horizontal -> if (delta > 0) ActivityRelease.Previous else ActivityRelease.Next
    delta > 0 -> ActivityRelease.Expand
    else -> ActivityRelease.Collapse
}

internal fun Modifier.activityDrag(
    id: Any, open: () -> Boolean, scrollable: () -> Boolean,
    progress: RuneMotion, pan: RuneMotion, quiet: Boolean,
    release: (ActivityRelease, Boolean) -> Unit
) = pointerInput(id, quiet) {
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val wasOpen = open()
        val distance = 128.dp.toPx()
        var total = Offset.Zero
        var horizontal: Boolean? = null
        var cancelled = true
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.singleOrNull()?.takeIf { it.id == first.id && !it.isConsumed } ?: break
            total += change.position - change.previousPosition
            if (horizontal == null && total.getDistance() > viewConfiguration.touchSlop) {
                horizontal = abs(total.x) > abs(total.y)
                // When large text or a short window requires scrolling the
                // expanded card, leave vertical gestures to the child.
                if (!horizontal && wasOpen && scrollable()) return@awaitEachGesture
            }
            if (horizontal != null) {
                change.consume()
                if (!quiet) {
                    if (horizontal) pan.snap(.5f + total.x / (distance * 2f))
                    else progress.snap((if (wasOpen) 1f else 0f) + total.y / distance)
                }
            }
            if (!change.pressed) {
                cancelled = false
                break
            }
        }
        if (horizontal != null) {
            val delta = (if (horizontal) total.x else total.y) / density
            release(activityRelease(horizontal, delta, cancelled), wasOpen)
        }
    }
}
