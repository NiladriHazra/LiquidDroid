package dev.runedroid.compose

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMenuSeparator
import io.github.neoruaa.glasmio.ui.GlasmioSheetState
import io.github.neoruaa.glasmio.ui.GlasmioSheetValue
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

// Each window inherits the host's modal backdrop. In a scaffold this can be
// a detached capture of the whole page, separate from the nearest pane.
public typealias GlassSheetState = GlasmioSheetState
public typealias GlassSheetValue = GlasmioSheetValue
public typealias GlassAlertButton = GlasmioAlertButtonSpec
public typealias GlassAlertRole = GlasmioAlertButtonRole
public typealias GlassAlertLayout = GlasmioAlertButtonLayout
public typealias GlassMenuLayer = LayerBackdrop

/** Insets for scroll content and fixed footers when [LiquidSheet] has a top bar. */
public val LocalLiquidSheetContentPadding: CompositionLocal<PaddingValues> = LocalGlasmioSheetContentPadding

/** Set [skipPartiallyExpanded] to false to enable the medium detent and optional [mediumHeight]. */
@Composable
public fun rememberLiquidSheetState(
    skipPartiallyExpanded: Boolean = true,
    initialValue: GlassSheetValue = if (skipPartiallyExpanded) GlassSheetValue.Large else GlassSheetValue.Medium,
    mediumHeight: Dp? = null,
    dragEnabled: Boolean = true,
    showsGrabber: Boolean = dragEnabled,
    expandFittedForKeyboard: Boolean = false,
    confirmValueChange: (GlassSheetValue) -> Boolean = { true },
): GlassSheetState = rememberGlasmioSheetState(
    skipPartiallyExpanded = skipPartiallyExpanded,
    initialValue = initialValue,
    mediumHeight = mediumHeight,
    dragEnabled = dragEnabled,
    showsGrabber = showsGrabber,
    expandFittedForKeyboard = expandFittedForKeyboard,
    confirmValueChange = confirmValueChange,
)

/**
 * Keep the sheet in [LiquidGlassHost]'s foreground and change [visible] to animate dismissal.
 * An explicit [sheetState] owns its detents. Use [fitContent] for a short, single-detent sheet.
 */
@Composable
public fun LiquidSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Sheet",
    sheetState: GlassSheetState = rememberLiquidSheetState(),
    fitContent: Boolean = false,
    edgeAttachedInCompactHeight: Boolean = false,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    prefersScrollingExpandsWhenScrolledToEdge: Boolean = true,
    topBar: (@Composable () -> Unit)? = null,
    topBarBlurProgress: Float = 0f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val feedback by rememberUpdatedState(LocalHapticFeedback.current)
    // Never pulse on initial presentation, keyboard expansion or programmatic closure.
    // A drag that returns to the same detent also remains silent.
    LaunchedEffect(sheetState, visible) {
        if (!visible || sheetState.skipPartiallyExpanded) return@LaunchedEffect
        var origin: GlassSheetValue? = null
        snapshotFlow {
            Triple(sheetState.isDragging, sheetState.isAnimationRunning, sheetState.currentValue)
        }.collect { (dragging, animating, settled) ->
            if (dragging) {
                if (origin == null) origin = settled
            } else if (!animating) {
                val start = origin
                origin = null
                if (start != null && start != GlassSheetValue.Hidden &&
                    settled != GlassSheetValue.Hidden && start != settled
                ) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
        }
    }
    GlasmioBottomSheet(
        visible = visible,
        onDismissRequest = {
            // The renderer invokes this only after an accepted user dismissal.
            onDismissRequest()
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        },
        modifier = modifier,
        title = title,
        skipPartiallyExpanded = sheetState.skipPartiallyExpanded,
        sheetState = sheetState,
        fitContent = fitContent,
        edgeAttachedInCompactHeight = edgeAttachedInCompactHeight,
        dismissOnClickOutside = dismissOnClickOutside,
        dismissOnBackPress = dismissOnBackPress,
        prefersScrollingExpandsWhenScrolledToEdge = prefersScrollingExpandsWhenScrolledToEdge,
        topBar = topBar,
        topBarBlurProgress = topBarBlurProgress,
        content = content,
    )
}

/**
 * Button callbacks own dismissal. This lets validation keep a field open.
 * Set [visible] to false in [onDismissRequest] and in actions that close the alert.
 */
@Composable
public fun LiquidAlert(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    buttons: List<GlassAlertButton>,
    modifier: Modifier = Modifier,
    message: String? = null,
    buttonLayout: GlassAlertLayout = GlassAlertLayout.Automatic,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val feedback = LocalHapticFeedback.current
    val actions = remember(buttons, feedback) {
        buttons.map { button ->
            if (!button.enabled) button else button.copy(onClick = {
                button.onClick()
                feedback.performHapticFeedback(
                    if (button.role == GlassAlertRole.Cancel) HapticFeedbackType.SegmentTick
                    else HapticFeedbackType.Confirm,
                )
            })
        }
    }
    GlasmioAlertDialog(
        visible = visible,
        onDismissRequest = {
            onDismissRequest()
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        },
        title = title,
        buttons = actions,
        modifier = modifier,
        message = message,
        buttonLayout = buttonLayout,
        content = content,
    )
}

/**
 * Keep [anchor] composed and connect its click to the supplied open action.
 * Count rows and separators separately for placement. Pass the supplied menu
 * layer to [LiquidMenuItem] and call close after committing a selection.
 */
@Composable
public fun LiquidMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    itemCount: Int,
    modifier: Modifier = Modifier,
    separatorCount: Int = 0,
    reserveCheckmarkSpace: Boolean = false,
    anchorEnabled: Boolean = true,
    onClosed: (() -> Unit)? = null,
    anchor: @Composable (open: () -> Unit) -> Unit,
    content: @Composable ColumnScope.(GlassMenuLayer, close: () -> Unit) -> Unit,
) {
    val feedback = LocalHapticFeedback.current
    val menu = remember(feedback, expanded) { MenuFeedback(feedback) }
    CompositionLocalProvider(LocalHapticFeedback provides menu) {
        GlasmioMenu(
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            itemCount = itemCount,
            modifier = modifier,
            separatorCount = separatorCount,
            reserveCheckmarkSpace = reserveCheckmarkSpace,
            anchorEnabled = anchorEnabled,
            onClosed = onClosed,
            anchor = anchor,
            content = content,
        )
    }
}

/** Leave [checked] null for a regular action. The popup supplies [backdrop] to its own rows. */
@Composable
public fun LiquidMenuItem(
    title: String,
    onClick: () -> Unit,
    backdrop: GlassMenuLayer,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    systemName: String? = null,
    icon: (@Composable () -> Unit)? = null,
) {
    val feedback = LocalHapticFeedback.current
    GlasmioMenuItem(
        title = title,
        onClick = {
            if (enabled) {
                val alreadyTicked = (feedback as? MenuFeedback)?.consumeGesture() == true
                onClick()
                if (!alreadyTicked) feedback.performHapticFeedback(
                    if (checked == null) HapticFeedbackType.VirtualKey else HapticFeedbackType.SegmentTick,
                )
            }
        },
        backdrop = backdrop,
        modifier = modifier,
        checked = checked,
        enabled = enabled,
        destructive = destructive,
        systemName = systemName,
        icon = icon,
    )
}

@Composable
public fun LiquidMenuSeparator(modifier: Modifier = Modifier) {
    GlasmioMenuSeparator(modifier = modifier)
}

// Scrubbing a menu already ticks as the highlighted row changes. A long press also
// generates its own feedback. Both deliver the ordinary click callback on activation.
private class MenuFeedback(private val parent: HapticFeedback) : HapticFeedback {
    private var gestureTicked = false

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        gestureTicked = hapticFeedbackType == HapticFeedbackType.SegmentFrequentTick ||
            hapticFeedbackType == HapticFeedbackType.LongPress
        parent.performHapticFeedback(hapticFeedbackType)
    }

    fun consumeGesture(): Boolean = gestureTicked.also { gestureTicked = false }
}
