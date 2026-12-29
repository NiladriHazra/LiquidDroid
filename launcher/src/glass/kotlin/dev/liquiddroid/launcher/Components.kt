package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.*
import dev.liquiddroid.liquid.ButtonStyle
import dev.liquiddroid.liquid.GlassAppearance

// Same controls and backdrop provider as the gallery. Never capture foreground icons
// into the wallpaper layer or draw a second border over a LiquidDroid surface.
@Composable
internal fun LauncherContainer(
    modifier: Modifier,
    wallpaper: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val style = LocalStyle.current
    val settings = GlassSettings(
        appearance = GlassAppearance.Dark,
        reducedTransparency = style.solid,
        refraction = style.needsGlass && !style.solid,
        diffusion = style.strength,
        adaptiveColor = true
    )
    LiquidDroidApp(settings, preserveMaterialTheme = false) {
        LiquidGlassHost(modifier, settings, backdrop = wallpaper, content = content)
    }
}

@Composable
internal fun HomePane(
    modifier: Modifier, shape: Shape? = null, clear: Boolean = false,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    if (!usesGlass()) {
        PlainPane(modifier, shape, onClick, onLongClick, content)
        return
    }
    val recipe = if (clear) GlassRecipe.Clear else GlassRecipe.RegularLarge
    if (shape == null) {
        LiquidPane(modifier, recipe, onClick = onClick, onLongClick = onLongClick, content = content)
    } else {
        LiquidPane(modifier, recipe, shape, onClick = onClick, onLongClick = onLongClick, content = content)
    }
}

@Composable
internal fun GlassButton(label: String, icon: Glyph, action: () -> Unit) {
    if (!usesGlass()) {
        PlainAction(label, icon, action)
        return
    }
    LiquidIconButton(
        onClick = action, size = 48.dp,
        modifier = Modifier.semantics { contentDescription = label }
    ) { Symbol(icon, 22.dp) }
}

@Composable
internal fun Pill(title: String, primary: Boolean = false, action: () -> Unit) {
    if (!usesGlass()) {
        PlainButton(title, primary, action)
        return
    }
    LiquidButton(
        title, action, modifier = Modifier.heightIn(min = 48.dp),
        style = if (primary) ButtonStyle.Prominent else ButtonStyle.Regular,
        size = GlassButtonSize.Medium
    )
}

@Composable
internal fun HomeSwitch(value: Boolean, change: (Boolean) -> Unit) {
    // Keep one accessibility/keyboard target on the labelled row. Direct touch and
    // thumb drag still reach the same switch and haptic path as the gallery.
    Box(Modifier.clearAndSetSemantics {}) {
        LiquidSwitch(value, change, modifier = Modifier.focusProperties { canFocus = false })
    }
}

@Composable
internal fun <T> ChoiceStrip(
    items: List<Pair<T, String>>, current: T, select: (T) -> Unit, modifier: Modifier
) {
    LiquidSegments(items, current, select, modifier = modifier, height = 44.dp)
}

@Composable
internal fun HomeLevel(
    value: Float, change: (Float) -> Unit, modifier: Modifier, range: ClosedFloatingPointRange<Float>,
    volume: Boolean = false, finished: (() -> Unit)? = null
) {
    if (!usesGlass()) {
        PlainLevel(value, change, modifier, range, finished)
    } else if (volume) {
        LiquidVolumeSlider(value, change, modifier, onValueChangeFinished = finished)
    } else {
        LiquidSlider(value, change, modifier, valueRange = range, onValueChangeFinished = finished)
    }
}

@Composable
internal fun TransportButton(label: String, enabled: Boolean, skip: Int = 0, pause: Boolean = false, action: () -> Unit) {
    val symbol = when {
        skip < 0 -> GlassSymbol.PreviousTrack
        skip > 0 -> GlassSymbol.NextTrack
        pause -> GlassSymbol.Pause
        else -> GlassSymbol.Play
    }
    val main = skip == 0
    if (usesGlass()) {
        // The label lives on the outer optical container, while its clickable
        // child owns pointer input. Expose availability on the labelled node too.
        LiquidIconButton(symbol, label, enabled = enabled, size = if (main) 56.dp else 48.dp,
            modifier = Modifier.semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
            }, iconSize = if (main) 26.dp else 22.dp, onClick = action)
    } else {
        PlainTransport(label, enabled, action) { LiquidIcon(symbol, null) }
    }
}

@Composable
internal fun Playhead(value: Float, modifier: Modifier, seek: (Float) -> Unit, scrubbing: (Boolean) -> Unit) {
    // LiquidSlider keeps its own thumb during a drag. A cancelled drag must never
    // seek, and a completed drag should send exactly one MediaController command.
    LiquidSlider(value, seek, modifier, isContinuous = false, onDragStateChange = scrubbing)
}

@Composable
internal fun Symbol(icon: Glyph, size: Dp = 24.dp, color: Color = Color.White) {
    // Map only names with a resolver in the shipped catalog. A few Android-specific
    // shortcuts need their own vector so they never collapse into a generic symbol.
    val symbol = when (icon) {
        Glyph.Music -> GlassSymbol.Named("music.note")
        Glyph.Plus -> GlassSymbol.Add
        Glyph.Minus -> GlassSymbol.Remove
        Glyph.Close -> GlassSymbol.Close
        Glyph.Search -> GlassSymbol.Search
        Glyph.Controls -> GlassSymbol.Named("slider.horizontal.3")
        Glyph.Edit -> GlassSymbol.Named("pencil")
        Glyph.Check -> GlassSymbol.Check
        Glyph.Left -> GlassSymbol.Back
        Glyph.Right -> GlassSymbol.Forward
        Glyph.Home -> GlassSymbol.Home
        Glyph.Wifi -> GlassSymbol.Named("wifi")
        Glyph.Camera -> GlassSymbol.Named("camera.fill")
        Glyph.Alarm -> GlassSymbol.Named("clock")
        Glyph.Display -> GlassSymbol.Named("sun.max.fill")
        Glyph.Sound -> GlassSymbol.Named("speaker.wave.2.fill")
        Glyph.Settings -> GlassSymbol.Settings
        Glyph.Calendar -> GlassSymbol.Named("calendar")
        Glyph.Notifications -> GlassSymbol.Named("bell.fill")
        Glyph.Files -> GlassSymbol.Named("folder")
        Glyph.Photos -> GlassSymbol.Named("photo")
        else -> null
    }
    if (symbol == null) VectorGlyph(icon, size, color) else LiquidIcon(symbol, null, size = size, tint = color)
}

internal fun iconShape(size: Dp): Shape = com.kyant.capsule.ContinuousRoundedRectangle(size * .245f)

// Icons draw their own adaptive artwork. LiquidDock is a selected-tab control
// with symbol-only items, so the launcher tray itself uses the library's pane.
@Composable
internal fun IconPane(
    modifier: Modifier, shape: Shape, inDock: Boolean, preview: Boolean,
    content: @Composable BoxScope.() -> Unit
) {
    val theme = LocalStyle.current.theme
    LiquidPane(modifier, GlassRecipe.Clear, shape) {
        if (theme.transmission > 0f) {
            Box(Modifier.matchParentSize().background(Color(theme.accent).copy(alpha = theme.transmission), shape))
        }
        content()
    }
}
