package dev.runedroid.compose

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.runedroid.liquid.LocalRuneHapticsEnabled
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop

private val LocalAppHost = staticCompositionLocalOf { false }

/** Individual import replacements also work in previews and isolated feature modules. */
@Composable
internal fun GlassControl(content: @Composable () -> Unit) {
    when {
        LocalAppHost.current -> content()
        !hasLiquidTheme() -> RuneDroidApp(content = content)
        else -> {
            // Keep a page's live backdrop and any overridden theme, font and haptics.
            val surface = rememberCanvasBackdrop(MaterialTheme.colorScheme.surface)
            CompositionLocalProvider(LocalGlassBackdrop providesDefault surface, content = content)
        }
    }
}

/**
 * Place once inside the app's Material theme, around its navigation graph.
 *
 * Existing Material controls keep their styling by default. Set [preserveMaterialTheme]
 * to false to use RuneDroid's Material palette, shapes and typography throughout [content].
 * If the app overrides system night mode, pass the same choice in [GlassSettings.appearance].
 *
 * Glass samples the theme surface until a screen supplies a [LiquidGlassHost] or
 * [LiquidWallpaperHost]. This wrapper adds no layout, insets or screen capture.
 * [strongHaptics] uses the optional Android VIBRATE permission when available.
 */
@Composable
public fun RuneDroidApp(
    settings: GlassSettings = GlassSettings(),
    strongHaptics: Boolean = false,
    preserveMaterialTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shapes = MaterialTheme.shapes
    val typography = MaterialTheme.typography
    val contentColor = LocalContentColor.current
    val textStyle = LocalTextStyle.current
    val selection = LocalTextSelectionColors.current
    val indication = LocalIndication.current
    val feedback = rememberLiquidTouchFeedback(
        strongHaptics && settings.haptics && LocalRuneHapticsEnabled.current,
    )
    CompositionLocalProvider(LocalHapticFeedback provides feedback) {
        LiquidGlassTheme(settings) {
            // Keep a single composition path when switching palettes so navigation
            // and remember state survive changes to preserveMaterialTheme.
            MaterialTheme(
                colorScheme = if (preserveMaterialTheme) colors else MaterialTheme.colorScheme,
                shapes = if (preserveMaterialTheme) shapes else MaterialTheme.shapes,
                typography = if (preserveMaterialTheme) typography else MaterialTheme.typography,
            ) {
                val surface = rememberCanvasBackdrop(MaterialTheme.colorScheme.surface)
                CompositionLocalProvider(
                    LocalAppHost provides true,
                    LocalContentColor provides (if (preserveMaterialTheme) contentColor else LocalContentColor.current),
                    LocalTextStyle provides (if (preserveMaterialTheme) textStyle else LocalTextStyle.current),
                    LocalTextSelectionColors provides (if (preserveMaterialTheme) selection else LocalTextSelectionColors.current),
                    LocalIndication provides (if (preserveMaterialTheme) indication else LocalIndication.current),
                    LocalGlassBackdrop providesDefault surface,
                ) {
                    // A surrounding live host may have separate sources for controls and sheets.
                    if (LocalGlassBackdrop.current === surface) {
                        GlasmioBackdropProvider(surface, content)
                    } else {
                        content()
                    }
                }
            }
        }
    }
}
