package dev.liquiddroid.compose.material3

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidIconButton
import dev.liquiddroid.liquid.ButtonStyle
import io.github.neoruaa.glasmio.core.LocalGlassColors

/**
 * Import-compatible Material button calls. [dev.liquiddroid.compose.LiquidDroidApp] shares one host across a screen.
 * Custom Material styling stays with the Material component. The caller owns all content,
 * including labels, accessibility descriptions and RowScope weight or alignment.
 */
@Composable
public fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = GlassControl {
    LiquidButton(onClick, modifier.buttonSize(), style = ButtonStyle.Prominent, enabled = enabled, content = content)
}

@Composable
public fun FilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = GlassControl {
    LiquidButton(onClick, modifier.buttonSize(), enabled = enabled, content = content)
}

@Composable
public fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = GlassControl {
    LiquidButton(onClick, modifier.buttonSize().outline(enabled), enabled = enabled, content = content)
}

@Composable
public fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = GlassControl {
    LiquidButton(onClick, modifier.buttonSize(), enabled = enabled) {
        val color = if (enabled) LocalGlassColors.current.accent else LocalContentColor.current
        CompositionLocalProvider(LocalContentColor provides color) { content() }
    }
}

@Composable
public fun ElevatedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = GlassControl {
    val surface = modifier.buttonSize().shadow(if (enabled) 2.dp else 0.dp, CircleShape, clip = false)
    LiquidButton(onClick, surface, enabled = enabled, content = content)
}

@Composable
public fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) = GlassControl {
    GlassIcon(onClick, modifier, enabled, prominent = false, content = content)
}

@Composable
public fun FilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) = GlassControl {
    GlassIcon(onClick, modifier, enabled, prominent = true, content = content)
}

@Composable
public fun OutlinedIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) = GlassControl {
    GlassIcon(onClick, modifier, enabled, prominent = false, outlined = true, content = content)
}

@Composable
public fun FilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) = GlassControl {
    GlassIcon(onClick, modifier, enabled, prominent = false, content = content)
}

@Composable
private fun GlassIcon(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    prominent: Boolean,
    outlined: Boolean = false,
    content: @Composable () -> Unit,
) {
    val target = modifier.minimumInteractiveComponentSize()
    LiquidIconButton(
        onClick = onClick, modifier = if (outlined) target.outline(enabled) else target,
        enabled = enabled, prominent = prominent, size = 40.dp,
    ) { content() }
}

private fun Modifier.buttonSize(): Modifier = minimumInteractiveComponentSize()
    .defaultMinSize(minWidth = ButtonDefaults.MinWidth)
    .height(ButtonDefaults.MinHeight)

@Composable
private fun Modifier.outline(enabled: Boolean): Modifier =
    border(1.dp, LocalGlassColors.current.content.copy(alpha = if (enabled) .32f else .12f), CircleShape)
