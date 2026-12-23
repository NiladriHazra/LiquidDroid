package dev.liquiddroid.compose

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.neoruaa.glasmio.ui.GlasmioBadgedBox as GlassBadgedBox
import io.github.neoruaa.glasmio.ui.GlasmioBarButtonItemBadge as GlassBarButtonItemBadge
import io.github.neoruaa.glasmio.ui.GlasmioTopBar as GlassTopBar
import io.github.neoruaa.glasmio.ui.GlasmioTopBarStyle as GlassTopBarStyle

public typealias GlassToolbarStyle = GlassTopBarStyle
public typealias GlassBadge = GlassBarButtonItemBadge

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
    GlassTopBar(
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
    GlassBadgedBox(badge, modifier) {
        LiquidIcon(symbol, contentDescription)
    }
}
