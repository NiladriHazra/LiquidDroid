package dev.liquiddroid.compose

import android.annotation.SuppressLint
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider as GlassBackdropProvider
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberStaticLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition

/**
 * Record a photo once and let moving glass share its source. Replace [image] to
 * change the wallpaper. For video or a scrolling background use [LiquidGlassHost].
 * Supply [LiquidGlassTheme] around the screen to customize the material.
 */
@Composable
public fun LiquidWallpaperHost(
    image: ImageBitmap,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    LiquidGlassTheme {
        LiquidWallpaperLayer(
            modifier = modifier,
            wallpaper = { Image(image, null, Modifier.fillMaxSize(), alignment, ContentScale.Crop) },
            overlay = { content() },
        )
    }
}

/**
 * A single source must draw directly into this layer. Nested independently moving layers
 * belong in a live host. An image change invalidates this recording and its shared mip levels.
 */
@SuppressLint("RestrictedApi") // The static layer factory is part of our pinned renderer.
@Composable
public fun LiquidWallpaperLayer(
    modifier: Modifier = Modifier,
    wallpaper: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.(LayerBackdrop) -> Unit,
) {
    val source = rememberStaticLayerBackdrop()
    GlassBackdropProvider(source) {
        Box(modifier) {
            Box(
                Modifier.fillMaxSize().layerBackdrop(source, reuseContent = true).trackBackdropPosition(source),
                content = wallpaper,
            )
            overlay(source)
        }
    }
}
