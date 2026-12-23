package dev.liquiddroid.compose

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The engine pulses before calling its owner, even for requests the owner rejects.
 * Defer only that tick to selectionFeedback. Gesture travel and other effects stay live.
 */
@Composable
internal fun DeferWheelTick(content: @Composable () -> Unit) {
    val owner = LocalHapticFeedback.current
    val filter = remember(owner) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (hapticFeedbackType != HapticFeedbackType.SegmentFrequentTick) {
                    owner.performHapticFeedback(hapticFeedbackType)
                }
            }
        }
    }
    CompositionLocalProvider(LocalHapticFeedback provides filter, content = content)
}

/** Observe consumed wheel travel without intercepting the gesture or taking over snapping. */
@Composable
internal fun Modifier.wheelDetents(enabled: Boolean, rowHeight: Dp = 24.dp): Modifier {
    if (!enabled) return this
    val height = with(LocalDensity.current) { rowHeight.roundToPx().coerceAtLeast(1) }
    val feedback = LocalHapticFeedback.current
    return nestedScroll(remember(height, feedback) { WheelTravel(height, feedback) })
}

private class WheelTravel(
    private val height: Int,
    private val feedback: HapticFeedback,
) : NestedScrollConnection {
    private var position = 0f
    private var row = 0
    private var lastTick = 0L

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Let the picker own inertial travel and the final snap. Only a finger
        // stretching past a detent earns an intermediate tick.
        if (source != NestedScrollSource.UserInput || consumed.y == 0f) return Offset.Zero
        position += consumed.y
        val next = (position / height).roundToInt()
        if (row != next) {
            // The picker already pulses on the final snap. Only mark rows crossed on the way
            // there. A one-row scroll, a key press and a tap retain their original single tick.
            val now = SystemClock.uptimeMillis()
            if (row != 0 && next != 0 && now - lastTick >= 65L) {
                feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                lastTick = now
            }
            row = next
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        position = 0f
        row = 0
        return Velocity.Zero
    }
}
