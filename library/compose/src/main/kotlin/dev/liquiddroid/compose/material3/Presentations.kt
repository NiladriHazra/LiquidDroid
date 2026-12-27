package dev.liquiddroid.compose.material3

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.liquiddroid.compose.GlassBehind
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.GlassRecipe
import dev.liquiddroid.compose.OverPage
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog as GlassAlertDialog
import kotlinx.coroutines.launch

private val SheetShape = ContinuousRoundedRectangle(38.dp)
private val MenuShape = RoundedCornerShape(22.dp)

/**
 * Import-compatible with Material's ModalBottomSheet, and driven by the same [SheetState]. Material
 * keeps the gestures, scrim and dismissal. The panel floats above the page as one pane of glass.
 */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    sheetGesturesEnabled: Boolean = true,
    shape: Shape = SheetShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    content: @Composable ColumnScope.() -> Unit,
): Unit = GlassControl {
    OverPage {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            sheetMaxWidth = sheetMaxWidth,
            sheetGesturesEnabled = sheetGesturesEnabled,
            shape = RectangleShape,
            containerColor = Color.Transparent,
            contentColor = contentColor,
            tonalElevation = 0.dp,
            scrimColor = scrimColor,
            dragHandle = null,
            contentWindowInsets = { WindowInsets(0) },
            properties = properties,
        ) {
            GlassBehind(SheetShape, GlassRecipe.RegularLarge, Modifier.fillMaxWidth().padding(8.dp)) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(contentWindowInsets())) {
                    if (dragHandle != null) {
                        Box(Modifier.align(Alignment.CenterHorizontally).sheetActions(sheetState, sheetGesturesEnabled, onDismissRequest)) {
                            dragHandle()
                        }
                    }
                    content()
                }
            }
        }
    }
}

/** The actions Material puts on its own handle, which this panel replaces. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.sheetActions(state: SheetState, enabled: Boolean, onDismissRequest: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    if (!enabled) return this
    return semantics(mergeDescendants = true) {
        dismiss {
            scope.launch { state.hide() }.invokeOnCompletion { if (!state.isVisible) onDismissRequest() }
            true
        }
        if (state.currentValue == SheetValue.PartiallyExpanded) {
            expand { scope.launch { state.expand() }; true }
        } else if (state.hasPartiallyExpandedState) {
            collapse { scope.launch { state.partialExpand() }; true }
        }
    }
}

/**
 * Import-compatible with Material's AlertDialog. The buttons sit side by side in equal widths.
 * Colors and shape belong to the glass and are accepted without effect.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
): Unit = GlassControl {
    OverPage {
        GlassAlertDialog(
            onDismissRequest = onDismissRequest,
            title = "",
            modifier = modifier,
            properties = properties,
            titleContent = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    icon?.invoke()
                    title?.invoke()
                    if (text != null) ProvideTextStyle(MaterialTheme.typography.bodyMedium, text)
                }
            },
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dismissButton != null) {
                    Box(Modifier.weight(1f), propagateMinConstraints = true) { dismissButton() }
                }
                Box(Modifier.weight(1f), propagateMinConstraints = true) { confirmButton() }
            }
        }
    }
}

/**
 * Import-compatible with Material's DropdownMenu. Material keeps placement, scrolling, focus and
 * dismissal, and its own DropdownMenuItem rows work inside unchanged.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun DropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = MenuShape,
    containerColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
): Unit = GlassControl {
    androidx.compose.material3.DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier, offset = offset,
        scrollState = scrollState, properties = properties, shape = MenuShape,
        containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp, border = border,
    ) {
        // Material composes these rows only while the menu shows, so a closed menu records nothing.
        OverPage {
            // The menu scrolls, which would cut the pane's shadow into a square edge.
            GlassBehind(MenuShape, GlassRecipe.RegularMedium, Modifier.clip(MenuShape)) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    Column(content = content)
                }
            }
        }
    }
}
