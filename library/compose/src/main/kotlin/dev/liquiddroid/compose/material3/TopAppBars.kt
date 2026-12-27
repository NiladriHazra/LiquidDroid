package dev.liquiddroid.compose.material3

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassBehind
import dev.liquiddroid.compose.GlassControl
import dev.liquiddroid.compose.GlassRecipe

/** Icon buttons in a bar share the bar's pane instead of adding a second one on top of it. */
internal val LocalSharedPane = staticCompositionLocalOf { false }

/**
 * Import-compatible with Material's TopAppBar. Navigation and actions float in glass, the page
 * scrolls beneath. Material keeps the layout, the [scrollBehavior] and dragging the bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun TopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
): Unit = GlassControl {
    androidx.compose.material3.TopAppBar(
        title = title, modifier = modifier,
        navigationIcon = { BarPane { navigationIcon() } }, actions = { BarPane(actions) },
        expandedHeight = expandedHeight, windowInsets = windowInsets,
        colors = colors.overGlass(), scrollBehavior = scrollBehavior,
    )
}

/** Import-compatible with Material's CenterAlignedTopAppBar. See [TopAppBar]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun CenterAlignedTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
): Unit = GlassControl {
    androidx.compose.material3.CenterAlignedTopAppBar(
        title = title, modifier = modifier,
        navigationIcon = { BarPane { navigationIcon() } }, actions = { BarPane(actions) },
        expandedHeight = expandedHeight, windowInsets = windowInsets,
        colors = colors.overGlass(), scrollBehavior = scrollBehavior,
    )
}

/** Import-compatible with Material's MediumTopAppBar. The title still collapses with [scrollBehavior]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun MediumTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    collapsedHeight: Dp = TopAppBarDefaults.MediumAppBarCollapsedHeight,
    expandedHeight: Dp = TopAppBarDefaults.MediumAppBarExpandedHeight,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
): Unit = GlassControl {
    androidx.compose.material3.MediumTopAppBar(
        title = title, modifier = modifier,
        navigationIcon = { BarPane { navigationIcon() } }, actions = { BarPane(actions) },
        collapsedHeight = collapsedHeight, expandedHeight = expandedHeight, windowInsets = windowInsets,
        colors = colors.overGlass(), scrollBehavior = scrollBehavior,
    )
}

/** Import-compatible with Material's LargeTopAppBar. The title still collapses with [scrollBehavior]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun LargeTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    collapsedHeight: Dp = TopAppBarDefaults.LargeAppBarCollapsedHeight,
    expandedHeight: Dp = TopAppBarDefaults.LargeAppBarExpandedHeight,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
): Unit = GlassControl {
    androidx.compose.material3.LargeTopAppBar(
        title = title, modifier = modifier,
        navigationIcon = { BarPane { navigationIcon() } }, actions = { BarPane(actions) },
        collapsedHeight = collapsedHeight, expandedHeight = expandedHeight, windowInsets = windowInsets,
        colors = colors.overGlass(), scrollBehavior = scrollBehavior,
    )
}

/**
 * Clears the bar color only where a page scrolls beneath. Text chosen for a colored bar would be
 * unreadable on the page, so it returns to the theme's page colors with the fill.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopAppBarColors.overGlass(): TopAppBarColors {
    if (!LocalOverContent.current) return this
    val scheme = MaterialTheme.colorScheme
    val plain = containerColor.alpha == 0f || containerColor == scheme.surface || containerColor == scheme.background
    val ink = scheme.onSurface
    return copy(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        navigationIconContentColor = if (plain) navigationIconContentColor else ink,
        titleContentColor = if (plain) titleContentColor else ink,
        actionIconContentColor = if (plain) actionIconContentColor else ink,
        subtitleContentColor = if (plain) subtitleContentColor else scheme.onSurfaceVariant,
    )
}

@Composable
private fun BarPane(content: @Composable RowScope.() -> Unit) {
    GlassBehind(CircleShape, GlassRecipe.RegularSmall, Modifier.padding(horizontal = 8.dp)) {
        CompositionLocalProvider(LocalSharedPane provides true) {
            Row(verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}
