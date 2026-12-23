package dev.liquiddroid.compose

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAdaptiveSlider as GlassAdaptiveSlider
import io.github.neoruaa.glasmio.ui.GlasmioIconButton as GlassIconButton
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl as GlassSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioStepper as GlassStepper
import io.github.neoruaa.glasmio.ui.GlasmioVolumeSlider as GlassVolumeSlider

private val percentageLabels = listOf("0%", "50%", "100%")

/**
 * Supply stable keys with accessible labels, including for icon-only items.
 * A null [selected] leaves the indicator hidden. Keep [itemContent] free of
 * side effects because the moving lens also draws it into its optical layer.
 */
@Composable
public fun <T> LiquidSegments(
    items: List<Pair<T, String>>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 32.dp,
    disabledItems: Set<T> = emptySet(),
    deferSelection: Boolean = false,
    onReselect: ((T) -> Unit)? = null,
    itemContent: (@Composable BoxScope.(value: T, selected: Boolean) -> Unit)? = null,
) {
    val request = selectionFeedback(selected, enabled)
    GlassSegmentedControl(
        items = items,
        selected = selected,
        onSelected = { next ->
            request(next)
            onSelected(next)
        },
        modifier = modifier,
        height = height,
        enabled = enabled,
        disabledItems = disabledItems,
        deferSelection = deferSelection,
        onReselect = onReselect,
        itemContent = itemContent,
    )
}

/** Selecting [adaptiveItem] expands that segment into a slider with its own value. */
@Composable
public fun <T> LiquidSegments(
    items: List<Pair<T, String>>,
    selected: T?,
    onSelected: (T) -> Unit,
    adaptiveItem: T,
    adaptiveValue: Float?,
    onAdaptiveValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    adaptiveEnabled: Boolean = enabled,
    hiddenItems: Set<T> = emptySet(),
    deferSelection: Boolean = false,
    showLabels: Boolean = false,
    adaptiveLabels: List<String> = percentageLabels,
    adaptiveDiscrete: Boolean = false,
    onAdaptiveValueChangeFinished: (() -> Unit)? = null,
    itemContent: (@Composable BoxScope.(value: T, selected: Boolean) -> Unit)? = null,
) {
    val request = selectionFeedback(selected, enabled)
    GlassSegmentedControl(
        items = items,
        selected = selected,
        onSelected = { next ->
            request(next)
            onSelected(next)
        },
        adaptiveItem = adaptiveItem,
        adaptiveValue = adaptiveValue,
        onAdaptiveValueChange = levelFeedback(
            adaptiveValue, enabled && adaptiveEnabled, onAdaptiveValueChange, discrete = adaptiveDiscrete,
        ),
        modifier = modifier,
        enabled = enabled,
        adaptiveEnabled = adaptiveEnabled,
        hiddenItems = hiddenItems,
        deferSelection = deferSelection,
        showLabels = showLabels,
        adaptiveLabels = adaptiveLabels,
        adaptiveDiscrete = adaptiveDiscrete,
        onAdaptiveValueChangeFinished = onAdaptiveValueChangeFinished,
        itemContent = itemContent,
    )
}

/**
 * A normalized level with three [labels]. Use null for an indeterminate level.
 * Set [discrete] to restrict input to the start, midpoint and end of the track.
 */
@Composable
public fun LiquidAdaptiveSlider(
    value: Float?,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    discrete: Boolean = false,
    showLabels: Boolean = false,
    labels: List<String> = percentageLabels,
    captionOverride: String? = null,
    deferSelection: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
    thumbContent: (@Composable () -> Unit)? = null,
) {
    GlassAdaptiveSlider(
        value = value,
        onValueChange = levelFeedback(value, enabled, onValueChange, discrete),
        modifier = modifier,
        enabled = enabled,
        discrete = discrete,
        showLabels = showLabels,
        labels = labels,
        captionOverride = captionOverride,
        deferSelection = deferSelection,
        onValueChangeFinished = onValueChangeFinished,
        thumbContent = thumbContent,
    )
}

/** A filled volume track with feedback when the caller accepts mute or full volume. */
@Composable
public fun LiquidVolumeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    GlassVolumeSlider(
        value, levelFeedback(value, enabled, onValueChange), modifier, enabled, onValueChangeFinished,
    )
}

/** A two-button stepper with a positive [step] and an inclusive [range]. */
@Composable
public fun LiquidStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    range: IntRange = Int.MIN_VALUE..Int.MAX_VALUE,
    enabled: Boolean = true,
    step: Int = 1,
    wraps: Boolean = false,
    autorepeat: Boolean = true,
    decreaseContentDescription: String = "Decrease",
    increaseContentDescription: String = "Increase",
) {
    val request = selectionFeedback(value, enabled, HapticFeedbackType.SegmentFrequentTick)
    GlassStepper(
        value = value,
        onValueChange = { next ->
            request(next)
            onValueChange(next)
        },
        modifier = modifier,
        range = range,
        enabled = enabled,
        step = step,
        wraps = wraps,
        autorepeat = autorepeat,
        decreaseContentDescription = decreaseContentDescription,
        increaseContentDescription = increaseContentDescription,
    )
}

/**
 * Circular action in a [LiquidGlassHost]. Provide an accessible name on the
 * icon or [modifier]. Leave [size] unset to use the current toolbar dimensions.
 */
@Composable
public fun LiquidIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    size: Dp? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    GlassIconButton(
        onClick = feedbackClick(enabled, onClick),
        modifier = modifier,
        enabled = enabled,
        backdrop = LocalGlassBackdrop.current,
        emphasis = if (prominent) GlassEmphasis.Prominent else GlassEmphasis.Regular,
        size = size,
        onLongClick = onLongClick,
        content = content,
    )
}
