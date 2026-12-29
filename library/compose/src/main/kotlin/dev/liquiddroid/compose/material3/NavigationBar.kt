package dev.liquiddroid.compose.material3

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem as MaterialNavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassBehind
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.GlassRecipe

private val BarHeight = 62.dp

/**
 * Import-compatible with Material's NavigationBar. The destinations float in a glass capsule with
 * a lens that slides to the selected one and can be dragged across them. The colors and elevation
 * of a solid bar have no meaning here and are accepted without effect.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
public fun NavigationBar(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    windowInsets: WindowInsets = NavigationBarDefaults.windowInsets,
    content: @Composable RowScope.() -> Unit,
): Unit = GlassControl {
    val choices = rememberChoices()
    Box(
        modifier.fillMaxWidth().windowInsetsPadding(windowInsets).padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassBehind(CircleShape, GlassRecipe.RegularMedium, Modifier.widthIn(max = 560.dp)) {
            Box(Modifier.height(BarHeight).padding(4.dp)) {
                CompositionLocalProvider(LocalChoices provides choices) {
                    Row(Modifier.fillMaxWidth().choiceRow(choices), content = content)
                }
                ChoiceLens(choices, BarHeight - 8.dp)
            }
        }
    }
}

/** Import-compatible with Material's NavigationBarItem. Use it inside [NavigationBar]. */
@Composable
public fun RowScope.NavigationBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: (@Composable () -> Unit)? = null,
    alwaysShowLabel: Boolean = true,
    colors: NavigationBarItemColors = NavigationBarItemDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    val choices = LocalChoices.current
    if (choices == null) {
        // The bar itself stayed on Material, for example behind a wrapper in another module.
        MaterialNavigationBarItem(
            selected, onClick, icon, modifier, enabled, label, alwaysShowLabel, colors, interactionSource,
        )
        return
    }
    val tint = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current
    val content: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CompositionLocalProvider(LocalContentColor provides tint) {
                icon()
                if (label != null && (alwaysShowLabel || selected)) {
                    ProvideTextStyle(MaterialTheme.typography.labelSmall, label)
                }
            }
        }
    }
    val choice = rememberChoice(choices, selected, enabled, onClick, content = content)
    Box(
        Modifier.choicePlace(choice).then(modifier).weight(1f).fillMaxHeight().choiceTarget(choices, choice),
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (label != null && !alwaysShowLabel && !selected) {
            // Icons are often decorative. Keep the app's localized label in the merged
            // semantics even while only the icon is visible. Never resize the item for it.
            Box(Modifier.matchParentSize().drawWithContent {}) { label() }
        }
    }
}
