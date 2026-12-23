package dev.liquiddroid.compose

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription as accessibilityLabel
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider as GlassIconProvider
import io.github.neoruaa.glasmio.icons.LocalGlasmioIconResolver as LocalGlassIconResolver
import io.github.neoruaa.glasmio.icons.LocalGlasmioIconTint as LocalGlassIconTint
import io.github.neoruaa.glasmio.icons.LocalGlasmioSymbolTypeface as LocalGlassSymbolTypeface
import io.github.neoruaa.glasmio.icons.SfIcon

/** A scalable symbol from the installed catalog or an app's own Compose vector. */
@Immutable
public sealed interface GlassSymbol {
    /** Opt into mirroring for direction-sensitive symbols such as navigation chevrons. */
    @Immutable
    public data class Named(val systemName: String, val autoMirror: Boolean = false) : GlassSymbol {
        init {
            require(systemName.isNotBlank()) { "A symbol needs a catalog name." }
        }
    }

    /** Draw this vector directly, respecting its own auto-mirroring setting. */
    @Immutable
    public data class Vector(val imageVector: ImageVector) : GlassSymbol

    public companion object {
        public val Back = Named("chevron.left", autoMirror = true)
        public val Forward = Named("chevron.right", autoMirror = true)
        public val Close = Named("xmark")
        public val Check = Named("checkmark")
        public val Add = Named("plus")
        public val Remove = Named("minus")
        public val More = Named("ellipsis")
        public val Search = Named("magnifyingglass")
        public val Home = Named("house")
        public val Settings = Named("gearshape")
        public val Share = Named("square.and.arrow.up")
        public val Trash = Named("trash")
        public val Heart = Named("heart")
        public val HeartFilled = Named("heart.fill")
        public val Star = Named("star")
        public val StarFilled = Named("star.fill")
        public val Play = Named("play.fill")
        public val Pause = Named("pause.fill")
        public val PreviousTrack = Named("backward.end.fill")
        public val NextTrack = Named("forward.end.fill")
        public val Replay = Named("arrow.counterclockwise")
        public val Refresh = Named("arrow.clockwise")
    }
}

/** Preserve an enclosing app's resolver, optional typeface and dynamic content tint. */
@Composable
internal fun ProvideLiquidIcons(content: @Composable () -> Unit) {
    GlassIconProvider(
        resolver = LocalGlassIconResolver.current,
        symbolTypeface = LocalGlassSymbolTypeface.current,
        defaultTint = LocalGlassIconTint.current,
        content = content,
    )
}

/** Pass null for [contentDescription] when a nearby label already names the action. */
@Composable
public fun LiquidIcon(
    symbol: GlassSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalGlassIconTint.current(),
) {
    require(size.value.isFinite() && size > 0.dp) { "Icon size must be finite and positive." }
    when (symbol) {
        is GlassSymbol.Named -> SfIcon(
            systemName = symbol.systemName, contentDescription = contentDescription,
            modifier = modifier, size = size, tint = tint, mirrored = symbol.autoMirror,
        )
        is GlassSymbol.Vector -> Icon(
            imageVector = symbol.imageVector, contentDescription = contentDescription,
            modifier = modifier.size(size), tint = tint,
        )
    }
}

/**
 * A named circular action. [size] sets the glass diameter independently of [iconSize].
 * The control owns the description so the icon is decorative to accessibility services.
 * Without a [LiquidGlassHost] the button samples a uniform theme surface. Supply a host
 * when a scrolling screen or image should remain visible through the lens.
 */
@Composable
public fun LiquidIconButton(
    symbol: GlassSymbol,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    require(contentDescription.isNotBlank()) { "An icon button needs an accessible action name." }
    require(size.value.isFinite() && size > 0.dp) { "Button size must be finite and positive." }
    LiquidGlassTheme {
        val surface = rememberCanvasBackdrop(MaterialTheme.colorScheme.surface)
        CompositionLocalProvider(LocalGlassBackdrop providesDefault surface) {
            LiquidIconButton(
                onClick = onClick,
                modifier = modifier.semantics { accessibilityLabel = contentDescription },
                enabled = enabled,
                prominent = prominent,
                size = size,
                onLongClick = onLongClick,
            ) {
                LiquidIcon(symbol, contentDescription = null, size = iconSize)
            }
        }
    }
}
