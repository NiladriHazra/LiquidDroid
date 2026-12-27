package dev.liquiddroid.compose.material3

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.liquid.ButtonStyle

/** Import-compatible with Material's FloatingActionButton. Shape, colors and elevation belong to the glass. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun FloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
): Unit = FloatingGlass(onClick, modifier, 56.dp, content)

/** Import-compatible with Material's SmallFloatingActionButton. See [FloatingActionButton]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun SmallFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
): Unit = FloatingGlass(onClick, modifier, 44.dp, content)

/** Import-compatible with Material's LargeFloatingActionButton. See [FloatingActionButton]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun LargeFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
): Unit = FloatingGlass(onClick, modifier, 88.dp, content)

/** Import-compatible with Material's ExtendedFloatingActionButton. See [FloatingActionButton]. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun ExtendedFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
): Unit = GlassControl {
    LiquidButton(onClick, modifier.height(56.dp), style = ButtonStyle.Prominent) { OnPrimary(true) { content() } }
}

/** Shows the [icon] alone while [expanded] is false. The [icon] needs its own description then. */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun ExtendedFloatingActionButton(
    text: @Composable () -> Unit,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    shape: Shape = CircleShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
) {
    if (!expanded) FloatingGlass(onClick, modifier, 56.dp, icon)
    else GlassControl {
        LiquidButton(onClick, modifier.height(56.dp), style = ButtonStyle.Prominent) {
            OnPrimary(true) {
                icon()
                Spacer(Modifier.width(12.dp))
                text()
            }
        }
    }
}

@Composable
private fun FloatingGlass(onClick: () -> Unit, modifier: Modifier, size: Dp, content: @Composable () -> Unit) {
    GlassControl {
        LiquidIconButton(onClick = onClick, modifier = modifier, prominent = true, size = size) {
            OnPrimary(true, content)
        }
    }
}
