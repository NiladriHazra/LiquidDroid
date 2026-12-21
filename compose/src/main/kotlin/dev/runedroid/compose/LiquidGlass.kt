package dev.runedroid.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.runedroid.liquid.ButtonStyle
import dev.runedroid.liquid.GlassAppearance
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.GlassAppearance as MaterialAppearance
import io.github.neoruaa.glasmio.core.glasmioTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSliderStyle
import io.github.neoruaa.glasmio.ui.GlasmioSliderTrackConfiguration
import io.github.neoruaa.glasmio.ui.GlasmioSwitch

/** The same appearance choice can follow a screen between Compose and Rune. */
@Immutable
public data class GlassSettings(
    val appearance: GlassAppearance = GlassAppearance.System,
    val reducedTransparency: Boolean = false,
    val refraction: Boolean = true,
    val adaptiveColor: Boolean = false,
    val diffusion: Float = 0.5f,
) {
    internal fun dark(system: Boolean): Boolean = when (appearance) {
        GlassAppearance.System -> system
        GlassAppearance.Light -> false
        GlassAppearance.Dark -> true
    }

    internal fun material(): MaterialAppearance = MaterialAppearance(
        liquidGlassEnabled = refraction,
        reduceTransparency = reducedTransparency,
        adaptiveColorScheme = adaptiveColor,
        glassDiffusion = diffusion,
    )
}

/** A shared appearance for screens that supply their own page-level backdrops. */
@Composable
public fun LiquidGlassTheme(
    settings: GlassSettings = GlassSettings(),
    font: FontFamily = FontFamily.Default,
    content: @Composable () -> Unit,
) {
    GlasmioTheme(
        isDark = settings.dark(isSystemInDarkTheme()),
        appearance = settings.material(),
        typography = glasmioTypography(font),
        content = content,
    )
}

/**
 * Draw [backdrop] once and pass its live layer to the controls in [content].
 * Place a scrolling image, canvas or an existing Compose screen in the first
 * slot. Keep the panes in the second slot to avoid recursive sampling.
 * An Android SurfaceView has its own compositor and is outside this layer.
 */
@Composable
public fun LiquidGlassHost(
    modifier: Modifier = Modifier,
    settings: GlassSettings = GlassSettings(),
    font: FontFamily = FontFamily.Default,
    backdrop: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassTheme(settings, font) {
        GlasmioBackdropHost(
            sampledContentClipped = true,
            modifier = modifier,
            sampledContent = { backdrop() },
            overlayContent = { content() },
        )
    }
}

/** Uniform canvas. Materials can reuse their result as they scroll over this color. */
@Composable
public fun LiquidGlassHost(
    background: Color,
    modifier: Modifier = Modifier,
    settings: GlassSettings = GlassSettings(),
    font: FontFamily = FontFamily.Default,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassTheme(settings, font) {
        GlasmioBackdropHost(sampledColor = background, modifier = modifier) { content() }
    }
}

public typealias GlassRecipe = NavigationGlassMaterial
public typealias GlassButtonSize = GlasmioButtonSize
public typealias GlassTrack = GlasmioSliderTrackConfiguration
public typealias GlassSliderStyle = GlasmioSliderStyle

/** No additional fill, border, highlight or pointer recognizer around the material. */
@Composable
public fun LiquidPane(
    modifier: Modifier = Modifier,
    recipe: GlassRecipe = GlassRecipe.RegularLarge,
    shape: Shape = ContinuousRoundedRectangle(32.dp),
    alignment: Alignment = Alignment.Center,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    GlassSurface(
        modifier = modifier,
        shape = shape,
        material = recipe,
        contentAlignment = alignment,
        onClick = onClick,
        onLongClick = onLongClick,
        content = content,
    )
}

@Composable
public fun LiquidButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Regular,
    size: GlassButtonSize = GlassButtonSize.Large,
    enabled: Boolean = true,
    loading: Boolean = false,
    destructive: Boolean = style == ButtonStyle.Destructive,
    content: @Composable RowScope.() -> Unit,
) {
    GlasmioButton(
        onClick = onClick,
        modifier = modifier,
        size = size,
        emphasis = if (style == ButtonStyle.Prominent) GlassEmphasis.Prominent else GlassEmphasis.Regular,
        destructive = destructive,
        enabled = enabled,
        loading = loading,
        content = content,
    )
}

@Composable
public fun LiquidButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Regular,
    enabled: Boolean = true,
    size: GlassButtonSize = GlassButtonSize.Large,
    loading: Boolean = false,
    destructive: Boolean = style == ButtonStyle.Destructive,
) {
    LiquidButton(onClick, modifier, style, size, enabled, loading, destructive) { Text(title) }
}

/** The moving lens prefers its nearest painted container, then the shared host. */
@Composable
public fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    GlasmioSwitch(checked, onCheckedChange, modifier, enabled)
}

@Composable
public fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    track: GlassTrack? = null,
    enabled: Boolean = true,
    sliderStyle: GlassSliderStyle = GlassSliderStyle.Default,
    isContinuous: Boolean = true,
    minimumValueContent: (@Composable () -> Unit)? = null,
    maximumValueContent: (@Composable () -> Unit)? = null,
    onDragStateChange: ((Boolean) -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    GlasmioSlider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        valueRange = valueRange,
        trackConfiguration = track,
        enabled = enabled,
        sliderStyle = sliderStyle,
        isContinuous = isContinuous,
        minimumValueContent = minimumValueContent,
        maximumValueContent = maximumValueContent,
        onDragStateChange = onDragStateChange,
        onValueChangeFinished = onValueChangeFinished,
    )
}
