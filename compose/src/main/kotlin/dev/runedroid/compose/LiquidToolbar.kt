package dev.runedroid.compose

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.ui.GlasmioBadgedBox
import io.github.neoruaa.glasmio.ui.GlasmioBarButtonItemBadge
import io.github.neoruaa.glasmio.ui.GlasmioTopBar
import io.github.neoruaa.glasmio.ui.GlasmioTopBarStyle

public typealias GlassToolbarStyle = GlasmioTopBarStyle
public typealias GlassBadge = GlasmioBarButtonItemBadge

/** A title and its floating actions share a backdrop and a press-responsive contact surface. */
@Composable
public fun LiquidToolbar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    style: GlassToolbarStyle = GlassToolbarStyle.Default,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    GlasmioTopBar(
        title, modifier = modifier, subtitle = subtitle, style = style,
        navigation = navigation, actions = actions,
    )
}

/** Show a status dot, a localized count or a short string on a toolbar icon. Null hides it. */
@Composable
public fun LiquidBadgedIcon(
    symbol: GlassSymbol,
    contentDescription: String,
    badge: GlassBadge?,
    modifier: Modifier = Modifier,
) {
    GlasmioBadgedBox(badge, modifier) {
        LiquidIcon(symbol, contentDescription)
    }
}
