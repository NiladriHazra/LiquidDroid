package dev.liquiddroid.compose

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import dev.liquiddroid.liquid.ButtonStyle
import dev.liquiddroid.liquid.GlassAppearance
import dev.liquiddroid.liquid.LocalRuneHapticsEnabled
import dev.liquiddroid.liquid.rememberSystemReducedTransparency
import io.github.neoruaa.glasmio.core.GlasmioTheme as GlassTheme
import io.github.neoruaa.glasmio.core.GlassAppearance as MaterialAppearance
import io.github.neoruaa.glasmio.core.glasmioTypography as glassTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost as GlassBackdropHost
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.ui.GlasmioButton as GlassButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize as SourceButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSlider as GlassSlider
import io.github.neoruaa.glasmio.ui.GlasmioSliderStyle as SourceSliderStyle
import io.github.neoruaa.glasmio.ui.GlasmioSliderTrackConfiguration as GlassSliderTrackConfiguration
import io.github.neoruaa.glasmio.ui.GlasmioSwitch as GlassSwitch

/** The same appearance choice can follow a screen between Compose and Rune. */
@Immutable
public data class GlassSettings(
    val appearance: GlassAppearance = GlassAppearance.System,
    val reducedTransparency: Boolean = false,
    val refraction: Boolean = true,
    val adaptiveColor: Boolean = false,
    val diffusion: Float = 0.5f,
    /** Allow touch feedback through the platform. System preferences still take precedence. */
    val haptics: Boolean = true,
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

private val LocalSettings = compositionLocalOf<GlassSettings?> { null }
private val LocalSystemReduced = compositionLocalOf { false }
private val LocalFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }
private val DefaultSettings = GlassSettings()

@Composable
internal fun hasLiquidTheme(): Boolean = LocalSettings.current != null

/** A shared appearance for screens that supply their own page-level backdrops.
 * Hosts inherit both settings and font. Each can be overridden independently. */
@Composable
public fun LiquidGlassTheme(
    settings: GlassSettings = LocalSettings.current ?: DefaultSettings,
    font: FontFamily = LocalFont.current,
    content: @Composable () -> Unit,
) {
    val systemReduced = if (LocalSettings.current == null) rememberSystemReducedTransparency() else LocalSystemReduced.current
    val effective = if (systemReduced && !settings.reducedTransparency) settings.copy(reducedTransparency = true) else settings
    if (LocalSettings.current == effective && LocalFont.current == font) {
        content()
        return
    }
    val feedback = rememberLiquidFeedback(settings.haptics)
    CompositionLocalProvider(
        LocalSettings provides effective,
        LocalSystemReduced provides systemReduced,
        LocalFont provides font,
        LocalHapticFeedback provides feedback,
        LocalRuneHapticsEnabled provides (LocalRuneHapticsEnabled.current && settings.haptics),
    ) {
        GlassTheme(
            isDark = settings.dark(isSystemInDarkTheme()),
            appearance = remember(effective) { effective.material() },
            typography = remember(font) { glassTypography(font) },
            content = { ProvideLiquidIcons(content) },
        )
    }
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
    settings: GlassSettings = LocalSettings.current ?: DefaultSettings,
    font: FontFamily = LocalFont.current,
    backdrop: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassTheme(settings, font) {
        GlassBackdropHost(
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
    settings: GlassSettings = LocalSettings.current ?: DefaultSettings,
    font: FontFamily = LocalFont.current,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassTheme(settings, font) {
        GlassBackdropHost(sampledColor = background, modifier = modifier) { content() }
    }
}

public typealias GlassRecipe = NavigationGlassMaterial
public typealias GlassButtonSize = SourceButtonSize
public typealias GlassTrack = GlassSliderTrackConfiguration
public typealias GlassSliderStyle = SourceSliderStyle

/**
 * Tappable panes use the material's own gesture handling. A pane with only
 * [onLongClick] leaves short taps and scrolling to its children or parent.
 * A keyboard user can open the same action with Menu or Shift+F10.
 */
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
        modifier = if (onClick == null && onLongClick != null) modifier.longPressOnly(onLongClick) else modifier,
        shape = shape,
        material = recipe,
        contentAlignment = alignment,
        onClick = if (onClick == null) null else feedbackClick(true, onClick),
        onLongClick = if (onClick == null) null else onLongClick,
        content = content,
    )
}

@Composable
private fun Modifier.longPressOnly(action: () -> Unit): Modifier {
    val current = rememberUpdatedState(action)
    val feedback = LocalHapticFeedback.current
    return semantics(mergeDescendants = true) {
        onLongClick { current.value(); true }
    }.onKeyEvent { event ->
        val shortcut = event.key == Key.Menu || (event.key == Key.F10 && event.isShiftPressed)
        if (shortcut && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) current.value()
            true
        } else false
    }.focusable().pointerInput(feedback) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if ((held.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
            held.consume()
            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
            current.value()
            do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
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
    GlassButton(
        onClick = feedbackClick(enabled && !loading, onClick),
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
    // The spinner exposes its own progress node. Put the name and progress
    // on one disabled button, keeping any description the caller supplied.
    val named = if (loading) modifier.clearAndSetSemantics {
        text = AnnotatedString(title)
        role = Role.Button
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        disabled()
    } else modifier
    LiquidButton(onClick, named, style, size, enabled, loading, destructive) { Text(title) }
}

/** Keep the keyboard cue inside the target. Both edges stay visible over variable glass. */
internal fun DrawScope.drawKeyboardFocus(left: Float = 0f, width: Float = size.width) {
    val inset = 2.dp.toPx()
    val bounds = Size(width - inset * 2, size.height - inset * 2)
    if (bounds.isEmpty()) return
    val origin = Offset(left + inset, inset)
    val curve = CornerRadius(bounds.minDimension / 2)
    drawRoundRect(Color.Black, origin, bounds, curve, style = Stroke(3.dp.toPx()))
    drawRoundRect(Color.White, origin, bounds, curve, style = Stroke(1.5.dp.toPx()))
}

/** The moving lens prefers its nearest painted container, then the shared host. */
@Composable
public fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val request = selectionFeedback(
        checked, enabled, if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
    )
    var down by remember(enabled) { mutableStateOf<Key?>(null) }
    val input = LocalInputModeManager.current
    var focused by remember { mutableStateOf(false) }
    val target = modifier
        .drawWithContent {
            drawContent()
            if (enabled && focused && input.inputMode == InputMode.Keyboard) drawKeyboardFocus()
        }
        .onFocusChanged {
            focused = it.isFocused
            if (!it.isFocused) down = null
        }
        .onKeyEvent { event ->
            if (!enabled || event.isAltPressed || event.isCtrlPressed || event.isMetaPressed || event.isShiftPressed) {
                down = null
                return@onKeyEvent false
            }
            when (event.key) {
                Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar -> {
                    if (event.type == KeyEventType.KeyDown) {
                        down = event.key
                    } else if (event.type == KeyEventType.KeyUp && down == event.key) {
                        down = null
                        request(!checked)
                        onCheckedChange(!checked)
                    } else return@onKeyEvent false
                    true
                }
                else -> false
            }
        }
        .focusable(enabled)
    GlassSwitch(checked, { next ->
        request(next)
        onCheckedChange(next)
    }, target, enabled)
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
    GlassSlider(
        value = value,
        onValueChange = levelFeedback(value, enabled, onValueChange, range = valueRange, track = track),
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
