package dev.liquiddroid.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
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
import io.github.neoruaa.glasmio.glass.GlassPressHighlight
import io.github.neoruaa.glasmio.glass.GlassSurface

internal const val PortableLenses = false

// Same controls and backdrop provider as the gallery. Never capture foreground icons
// into the wallpaper layer or draw a second border over a LiquidDroid surface.
@Composable
internal fun LauncherContainer(
    modifier: Modifier,
    wallpaper: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val settings = LocalStyle.current.glassSettings()
    LiquidDroidApp(settings, preserveMaterialTheme = false) {
        // Like the gallery's Glass page, record this single still wallpaper
        // once. All moving surfaces reuse the recording and its mip levels.
        LiquidWallpaperLayer(modifier = modifier, wallpaper = wallpaper) { content() }
    }
}

private fun Preferences.glassSettings() = GlassSettings(
    appearance = GlassAppearance.Dark,
    reducedTransparency = solid,
    refraction = needsGlass && !solid,
    diffusion = strength,
    adaptiveColor = true
)

@Composable
internal fun SettingsColumn(
    modifier: Modifier, horizontalAlignment: Alignment.Horizontal, content: @Composable ColumnScope.() -> Unit
) {
    // Gallery lists use a uniform backdrop so their lenses never sample a
    // wallpaper hidden behind an opaque settings page. The preview has its own host.
    val background = io.github.neoruaa.glasmio.core.LocalGlassColors.current.groupedBackground
    LiquidGlassHost(background = background, modifier = Modifier.fillMaxSize()) {
        Column(modifier, horizontalAlignment = horizontalAlignment, content = content)
    }
}

@Composable
internal fun PreviewBackdrop(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    // A plan can preview a new wallpaper, finish and diffusion before committing.
    LiquidGlassHost(modifier, LocalStyle.current.glassSettings(),
        backdrop = { Box(Modifier.fillMaxSize().wallpaperPreview()) },
        content = content)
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
    // The title in a gallery toolbar spans its whole width. An icon-sized
    // semantics node behind that title may be fully occluded. Publish the
    // button on the full, unscaled hit target, including in a merged group.
    LiquidIconButton(onClick = action, size = 48.dp, modifier = Modifier.clearAndSetSemantics {
        role = Role.Button
        contentDescription = label
        onClick { action(); true }
    }) {
        Symbol(icon, 22.dp, LocalContentColor.current)
    }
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
    if (!usesGlass()) {
        androidx.compose.material3.Switch(value, onCheckedChange = null)
        return
    }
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
    if (usesGlass()) LiquidSegments(items, current, select, modifier = modifier, height = 44.dp)
    else PlainChoiceStrip(items, current, select, modifier)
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
internal fun RowScope.PrimaryTransport(
    label: String, enabled: Boolean, pause: Boolean, compact: Boolean, action: () -> Unit
) {
    // Match the gallery's FadePlaybackActions on both sides of its width threshold.
    if (compact || !enabled || !usesGlass()) {
        TransportButton(label, enabled, pause = pause, action = action)
    } else {
        LiquidButton(onClick = action, modifier = Modifier.weight(1f), style = ButtonStyle.Prominent) {
            LiquidIcon(if (pause) GlassSymbol.Pause else GlassSymbol.Play, null, size = 16.dp)
            androidx.compose.material3.Text(label, maxLines = 1)
        }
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
        val size = if (main) 52.dp else 48.dp
        if (enabled) {
            LiquidIconButton(symbol, label, prominent = main, size = size, onClick = action)
        } else {
            // Suppress the descendant action and its separate virtual label.
            // A missing transport command gets one non-clickable, disabled node.
            Box(Modifier.clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                disabled()
            }) {
                LiquidIconButton(onClick = {}, enabled = false, size = size) {
                    LiquidIcon(symbol, null, size = 22.dp)
                }
            }
        }
    } else {
        PlainTransport(label, enabled, action) { LiquidIcon(symbol, null) }
    }
}

@Composable
internal fun Playhead(value: Float, modifier: Modifier, seek: (Float) -> Unit, preview: (Float?) -> Unit) {
    if (!usesGlass()) {
        PlainPlayhead(value, modifier, seek, preview)
        return
    }
    // Keep the gallery's thumb, tracking and haptics. Continuous mode reports
    // the moving thumb but also calls onValueChangeFinished on cancellation.
    // Observe release on this slider only, without consuming any touch input.
    val drag = remember { SeekGesture() }
    val release: (android.view.MotionEvent) -> Unit = remember(drag) {
        { event: android.view.MotionEvent ->
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP &&
                (android.os.Build.VERSION.SDK_INT < 33 || event.flags and android.view.MotionEvent.FLAG_CANCELED == 0)) {
                drag.pointerUp()
            }
        }
    }
    LiquidSlider(value, { next ->
        if (drag.dragging) {
            drag.preview(next)
            preview(next)
        } else seek(next)
    }, modifier.motionEventSpy(release), onDragStateChange = { active ->
        if (active) {
            drag.begin()
            preview(value)
        } else {
            val target = drag.finish()
            preview(null)
            if (target != null && target != value) seek(target)
        }
    })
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
    val light = LocalLight.current
    val region = remember { mutableStateOf(Rect.Zero) }
    // The cell owns tap, long press and drag. Supply that contact to the same
    // GlassSurface used by LiquidPane so the icon never adds a second tap target.
    val press = remember(light) {
        derivedStateOf<GlassPressHighlight?>(structuralEqualityPolicy()) {
            val point = light.touch
            if (!point.isSpecified || !region.value.contains(point)) return@derivedStateOf null
            val bounds = region.value
            val relative = point - bounds.topLeft
            val power = light.energy.value
            if (power <= 0f) null else GlassPressHighlight(power,
                Offset(relative.x / bounds.width, relative.y / bounds.height))
        }
    }
    GlassSurface(
        modifier = if (preview || (!light.interactive && paintProbe != "stableLight")) modifier else modifier.onGloballyPositioned {
            region.value = it.boundsInRoot()
        },
        shape = shape,
        material = GlassRecipe.Clear,
        preserveBackdropColors = true,
        pressHighlight = if (preview || (!light.interactive && paintProbe != "stableLight")) null else ({ press.value })
    ) {
        if (theme.transmission > 0f) {
            Box(Modifier.matchParentSize().background(Color(theme.accent).copy(alpha = theme.transmission), shape))
        }
        content()
    }
}

@Composable
internal fun CatalogProgress() = io.github.neoruaa.glasmio.ui.GlasmioActivityIndicator()

@Composable
internal fun PlaybackProgress(ratio: Float, quiet: Boolean) {
    if (usesGlass()) {
        io.github.neoruaa.glasmio.ui.GlasmioProgressView(ratio, Modifier.fillMaxWidth(),
            animated = !quiet, progressTintColor = Color.White, trackTintColor = Frost)
    } else {
        PlainProgress(ratio)
    }
}
