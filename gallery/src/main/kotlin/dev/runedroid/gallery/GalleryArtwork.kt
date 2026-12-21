package dev.runedroid.gallery

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.annotation.MainThread
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/** A navigation transition and the split pane can request the same image at once. */
internal class GalleryArtwork(private val resources: Resources, private val scope: CoroutineScope) {
    // Retain just the most recent pair. A screen displaying an evicted image
    // still owns its bitmap until the composition leaves the screen.
    private val images = LruCache<Int, Deferred<ImageBitmap>>(2)

    @MainThread
    fun load(@DrawableRes id: Int): Deferred<ImageBitmap> =
        images.get(id) ?: scope.async(Dispatchers.IO) {
            requireNotNull(BitmapFactory.decodeResource(resources, id))
                .apply { prepareToDraw() }.asImageBitmap()
        }.also { images.put(id, it) }
}

private val LocalGalleryArtwork = staticCompositionLocalOf<GalleryArtwork> { error("Missing gallery artwork") }

private fun imageId(photo: Boolean, dark: Boolean) = when {
    photo -> R.drawable.lagoon
    dark -> R.drawable.rune_pearl_dark
    else -> R.drawable.rune_pearl_light
}

@Composable
internal fun WithGalleryArtwork(
    initial: Page, photo: Boolean, dark: Boolean, onPresented: () -> Unit,
    content: @Composable () -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val images = remember(resources, scope) { GalleryArtwork(resources, scope) }
    // Keep drawing the real page behind the launch surface. No pre-draw
    // blocking, fixed splash delay or main-thread bitmap decoding.
    LaunchedEffect(images) {
        if (initial == Page.Adaptive) {
            val light = images.load(imageId(false, false))
            val shade = images.load(imageId(false, true))
            light.await()
            shade.await()
        } else if (initial == Page.Glass) {
            images.load(imageId(photo, dark)).await()
        }
        withFrameNanos { }
        withFrameNanos { }
        onPresented()
    }
    CompositionLocalProvider(LocalGalleryArtwork provides images, content = content)
}

@Composable
internal fun Wallpaper(photo: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val images = LocalGalleryArtwork.current
    val target = imageId(photo, dark)
    // Keep the previous image visible while an uncached replacement loads.
    val image by produceState<ImageBitmap?>(null, images, target) {
        value = images.load(target).await()
    }
    Box(modifier.fillMaxSize().background(LocalGlassColors.current.groupedBackground)) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
