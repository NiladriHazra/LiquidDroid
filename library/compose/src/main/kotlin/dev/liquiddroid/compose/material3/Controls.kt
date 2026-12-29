package dev.liquiddroid.compose.material3

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.GlassTrack
import dev.liquiddroid.compose.LiquidSlider
import dev.liquiddroid.compose.LiquidSwitch
import kotlinx.coroutines.awaitCancellation

/** A null [onCheckedChange] leaves interaction and accessibility to the enclosing row. */
@Composable
public fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = GlassControl {
    if (onCheckedChange == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            // Keep the enabled appearance, but hide the inner toggle action and hit-test
            // the transparent sibling. No events are consumed, so a toggleable row still works.
            Box(Modifier.clearAndSetSemantics { }) {
                LiquidSwitch(checked, {}, Modifier.focusProperties { canFocus = false }, enabled)
                Spacer(Modifier.matchParentSize().pointerInput(Unit) { awaitCancellation() })
            }
        }
        return@GlassControl
    }
    val target = modifier.minimumInteractiveComponentSize().wrapContentSize()
    LiquidSwitch(checked, onCheckedChange, target, enabled)
}

/** [steps] counts interior stops. Both endpoints are selectable in the original [valueRange]. */
@Composable
public fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) = GlassControl {
    require(steps >= 0) { "Slider steps must be nonnegative." }
    val track = remember(steps) {
        if (steps == 0) null else GlassTrack(numberOfTicks = Math.addExact(steps, 2), allowsTickValuesOnly = true)
    }
    LiquidSlider(
        value = value, onValueChange = onValueChange, modifier = modifier.minimumInteractiveComponentSize(),
        valueRange = valueRange, track = track, enabled = enabled, onValueChangeFinished = onValueChangeFinished,
    )
}
