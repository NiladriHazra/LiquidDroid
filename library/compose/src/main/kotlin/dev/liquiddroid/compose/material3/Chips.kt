package dev.liquiddroid.compose.material3

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ChipColors
import androidx.compose.material3.ChipElevation
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SelectableChipElevation
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassButtonSize
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.liquid.ButtonStyle

/** Import-compatible with Material's AssistChip. Shape, colors, elevation and border belong to the glass. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun AssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    colors: ChipColors? = null,
    elevation: ChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
): Unit = GlassChip(onClick, modifier, enabled, false, leadingIcon, label, trailingIcon)

/** Import-compatible with Material's SuggestionChip. See [AssistChip]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun SuggestionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    colors: ChipColors? = null,
    elevation: ChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
): Unit = GlassChip(onClick, modifier, enabled, false, icon, label, null)

/** Import-compatible with Material's FilterChip. The selected chip fills with the app's main color. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    colors: SelectableChipColors? = null,
    elevation: SelectableChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
): Unit = GlassChip(onClick, modifier.selectable(selected), enabled, selected, leadingIcon, label, trailingIcon)

/** Import-compatible with Material's InputChip. An [avatar] takes the place of the leading icon. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun InputChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    avatar: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape? = null,
    colors: SelectableChipColors? = null,
    elevation: SelectableChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
): Unit = GlassChip(onClick, modifier.selectable(selected), enabled, selected, avatar ?: leadingIcon, label, trailingIcon)

@Composable
private fun GlassChip(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    filled: Boolean,
    leading: (@Composable () -> Unit)?,
    label: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)?,
) = GlassControl {
    LiquidButton(
        onClick = onClick, modifier = modifier.minimumInteractiveComponentSize(), enabled = enabled,
        style = if (filled) ButtonStyle.Prominent else ButtonStyle.Regular, size = GlassButtonSize.Medium,
    ) {
        OnPrimary(filled && enabled) {
            leading?.invoke()
            ProvideTextStyle(MaterialTheme.typography.labelLarge, label)
            trailing?.invoke()
        }
    }
}

private fun Modifier.selectable(on: Boolean): Modifier = semantics {
    role = Role.Checkbox
    selected = on
}

/** Import-compatible with Material's IconToggleButton. The checked state fills with the app's main color. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun IconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconToggleButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape? = null,
    content: @Composable () -> Unit,
): Unit = GlassToggle(checked, onCheckedChange, modifier, enabled, content)

/** Import-compatible with Material's FilledIconToggleButton. See [IconToggleButton]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun FilledIconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: IconToggleButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
): Unit = GlassToggle(checked, onCheckedChange, modifier, enabled, content)

/** Import-compatible with Material's FilledTonalIconToggleButton. See [IconToggleButton]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun FilledTonalIconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: IconToggleButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
): Unit = GlassToggle(checked, onCheckedChange, modifier, enabled, content)

/** Import-compatible with Material's OutlinedIconToggleButton. See [IconToggleButton]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun OutlinedIconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: IconToggleButtonColors? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
): Unit = GlassToggle(checked, onCheckedChange, modifier, enabled, content)

@Composable
private fun GlassToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable () -> Unit,
) = GlassControl {
    LiquidIconButton(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier.minimumInteractiveComponentSize().semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
        },
        enabled = enabled, prominent = checked, size = 40.dp,
    ) { OnPrimary(checked && enabled, content) }
}
