package dev.liquiddroid.launcher

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs

private const val TRAVEL_DP = 340f

// A distinct owner prevents a late cancellation from undoing a newer Back or Home action.
internal class ControlDrag(start: Float, private val priorTargetOpen: Boolean) {
    var progress = start
        private set

    fun move(deltaDp: Float) {
        // Keep the dismiss handle composed even when the finger crosses the closed position.
        progress = (progress + deltaDp / TRAVEL_DP).coerceIn(.001f, 1f)
    }

    fun finish(velocityDp: Float?, settle: (Boolean, Float) -> Unit) {
        if (velocityDp == null) {
            settle(priorTargetOpen, 0f)
            return
        }
        val speed = velocityDp.takeIf { it.isFinite() }?.coerceIn(-2400f, 2400f) ?: 0f
        settle(keepControlsOpen(progress, speed, priorTargetOpen), speed / TRAVEL_DP)
    }
}

// Compose sends a consumed up for ACTION_CANCEL. A missing or extra finger also ends ownership.
internal fun List<PointerInputChange>.activePointer(id: PointerId): PointerInputChange? =
    singleOrNull()?.takeIf { it.id == id && !it.isConsumed }

internal fun Modifier.homeSwipes(home: Home, scroll: ScrollState) =
    if (home.editing) this else verticalSwipes(home, scroll)

internal fun Modifier.controlHandle(home: Home) = verticalSwipes(home, null)

// Only the header and the bottom grip use the handle path. Sliders and the body retain scrolling.
private fun Modifier.verticalSwipes(home: Home, scroll: ScrollState?) = pointerInput(home, scroll) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val handle = scroll == null
        val right = down.position.x > size.width * .62f && down.position.y < TRAVEL_DP * density * .77f
        var captured = false
        var drag: ControlDrag? = null
        var release: Float? = null
        val speed = VelocityTracker()
        speed.addPosition(down.uptimeMillis, Offset.Zero)
        var travel = Offset.Zero
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.activePointer(down.id) ?: return@awaitEachGesture
                // Both positions use this frame's coordinates. The handle can move under a still finger.
                val step = pointer.position - pointer.previousPosition
                travel += step
                if (!captured) {
                    // A busy input dispatcher may coalesce every MOVE. An UP
                    // far from DOWN is still a swipe. Consume it before the
                    // widget treats it as a Calendar or Clock tap.
                    if (travel.getDistance() < viewConfiguration.touchSlop) {
                        if (!pointer.pressed) return@awaitEachGesture
                        continue
                    }
                    if (abs(travel.x) >= abs(travel.y)) return@awaitEachGesture
                    if (handle || (right && travel.y > 0)) {
                        drag = home.beginControlDrag()
                    } else {
                        val canScroll = if (travel.y < 0) scroll.canScrollForward else scroll.canScrollBackward
                        if (canScroll) return@awaitEachGesture
                    }
                }
                pointer.consume()
                speed.addPosition(pointer.uptimeMillis, travel)
                drag?.let { home.moveControls(it, (if (captured) step.y else travel.y) / density) }
                captured = true
                if (!pointer.pressed) {
                    release = speed.calculateVelocity().y / density
                    break
                }
            }
        } finally {
            drag?.let { home.endControlDrag(it, release) }
        }
        if (drag == null && abs(travel.y) > TRAVEL_DP * density * .14f) home.browse(travel.y > 0)
    }
}
