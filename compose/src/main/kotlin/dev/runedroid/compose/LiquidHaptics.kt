package dev.runedroid.compose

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
