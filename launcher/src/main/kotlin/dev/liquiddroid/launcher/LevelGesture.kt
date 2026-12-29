package dev.liquiddroid.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs

// One recognizer for audio level, brightness and timeline. Taps commit on release. Wait
// for a horizontal win before changing anything while scrolling the controls vertically.
@Composable
internal fun Modifier.adjustOnDrag(
    key: Any, preview: (Float) -> Unit, finish: (Float?) -> Unit
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pending by rememberUpdatedState(preview)
    val commit by rememberUpdatedState(finish)
    return pointerInput(key, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            var horizontal = false
            var released: Float? = null
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val point = event.changes.singleOrNull { it.id == down.id } ?: break
                    if (event.changes.size != 1 || point.isConsumed) break
                    val delta = point.position - down.position
                    val fraction = (point.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val value = if (rtl) 1f - fraction else fraction
                    if (!horizontal && delta.getDistance() >= viewConfiguration.touchSlop) {
                        if (abs(delta.x) <= abs(delta.y)) break
                        horizontal = true
                    }
                    if (!point.pressed) {
                        point.consume()
                        released = value
                        break
                    }
                    if (horizontal) {
                        point.consume()
                        pending(value)
                    }
                }
            } finally {
                commit(released)
            }
        }
    }
}
