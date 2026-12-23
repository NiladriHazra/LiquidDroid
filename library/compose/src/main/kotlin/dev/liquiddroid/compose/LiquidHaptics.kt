package dev.liquiddroid.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** Keep a stable delegate for running gestures and effects that captured the old provider. */
@Composable
internal fun rememberLiquidFeedback(enabled: Boolean): HapticFeedback {
    val parent = rememberUpdatedState(LocalHapticFeedback.current)
    val active = rememberUpdatedState(enabled)
    return remember {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (active.value) parent.value.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
}

/** The underlying gesture detector owns cancellation, long press and touch slop. */
@Composable
internal fun feedbackClick(enabled: Boolean, action: () -> Unit): () -> Unit {
    val feedback = LocalHapticFeedback.current
    return {
        if (enabled) {
            action()
            feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)
        }
    }
}

private class PendingChoice<T>(val value: T)

/** Discrete values own every stop. A continuous drag only ticks at its limits. */
@Composable
internal fun levelFeedback(
    value: Float?, enabled: Boolean, onChange: (Float) -> Unit,
    discrete: Boolean = false,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    track: GlassTrack? = null,
): (Float) -> Unit {
    val request = selectionFeedback(value, enabled)
    val minimum = track?.enabledRange?.start ?: 0f
    val maximum = track?.enabledRange?.endInclusive ?: 1f
    return { next ->
        if (enabled && next != value) {
            val span = range.endInclusive - range.start
            val fraction = if (span > 0f) (next - range.start) / span else 0f
            if (discrete || fraction <= minimum + 1e-6f || fraction >= maximum - 1e-6f) {
                // The underlying slider already owns haptics at explicit tick marks.
                if (track?.ticks?.none { kotlin.math.abs(it.position - fraction) <= 1e-6f } != false) {
                    request(next)
                }
            }
        }
        onChange(next)
    }
}

/**
 * Arm one tick for a user request. Programmatic changes and rejected requests stay quiet.
 * A pending choice expires on the next composition, including when the host does nothing.
 */
@Composable
internal fun <T> selectionFeedback(
    current: T,
    enabled: Boolean,
    type: HapticFeedbackType = HapticFeedbackType.SegmentTick,
): (T) -> Unit {
    val pending = remember { mutableStateOf<PendingChoice<T>?>(null) }
    CommitChoice(pending, current, enabled, type)
    return { next ->
        if (enabled && current != next) pending.value = PendingChoice(next)
    }
}

// Isolate the pending-state read so clearing it never recomposes the control itself.
@Composable
private fun <T> CommitChoice(
    pending: MutableState<PendingChoice<T>?>,
    current: T,
    enabled: Boolean,
    type: HapticFeedbackType,
) {
    val choice = pending.value ?: return
    val feedback = LocalHapticFeedback.current
    SideEffect {
        pending.value = null
        if (enabled && current == choice.value) feedback.performHapticFeedback(type)
    }
}
