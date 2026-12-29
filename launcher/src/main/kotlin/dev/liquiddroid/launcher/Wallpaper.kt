package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// One decode per Home, shared by the actual surface, lens and appearance previews.
internal val LocalLagoon = staticCompositionLocalOf<Bitmap?> { null }

@Composable
internal fun rememberLagoon(): Bitmap? {
    val assets = LocalContext.current.assets
    val image by produceState<Bitmap?>(null, assets) {
        value = withContext(Dispatchers.IO) {
            try {
                assets.open("lagoon.jpg").use { BitmapFactory.decodeStream(it) }
            } catch (_: java.io.IOException) {
                null // Slate remains legible if a damaged install cannot read the asset.
            }
        }
    }
    return image
}

private fun backdrop(photo: Bitmap, sky: Sky, w: Int, h: Int): Bitmap {
    val image = createBitmap(w, h)
    val scale = maxOf(w.toFloat() / photo.width, h.toFloat() / photo.height)
    val x = (w - photo.width * scale) / 2f
    val y = (h - photo.height * scale) / 2f
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val tones = ColorMatrix()
    when (sky) {
        Sky.Lagoon -> Unit
        Sky.Dusk -> tones.setScale(1.08f, .74f, .86f, 1f)
        Sky.Alpine -> tones.setScale(.68f, .98f, .88f, 1f)
        Sky.Ink -> tones.setSaturation(.06f)
    }
    paint.colorFilter = ColorMatrixColorFilter(tones)
    Canvas(image).apply {
        drawBitmap(photo, null, RectF(x, y, w - x, h - y), paint)
        // Neutral attenuation behind white labels, including bright water and sand.
        drawColor(if (sky == Sky.Ink) 0x99000000.toInt() else 0x59000000)
    }
    return image
}

@Composable
internal fun rememberWallpaper(sky: Sky, window: IntSize, photo: Bitmap? = LocalLagoon.current): Bitmap? {
    val wall by produceState<Bitmap?>(null, sky, window, photo) {
        if (photo != null && window.width > 0 && window.height > 0) {
            value = withContext(Dispatchers.Default) {
                val scale = (1120f / maxOf(window.width, window.height)).coerceAtMost(1f)
                backdrop(photo, sky, (window.width * scale).roundToInt().coerceAtLeast(1),
                    (window.height * scale).roundToInt().coerceAtLeast(1))
            }
        }
    }
    return wall
}

internal fun Modifier.wallpaper(bitmap: Bitmap?) = drawWithCache {
    val image = bitmap?.asImageBitmap()
    onDrawBehind {
        if (image != null) drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
    }
}

// The settings sample is a window onto the same wallpaper and shares
// Home's shader. No second full-size surface is captured for the preview.
internal data class WallpaperFrame(val image: ImageBitmap, val window: IntSize)
internal val LocalWallpaperFrame = staticCompositionLocalOf<WallpaperFrame?> { null }

@Composable
internal fun Modifier.wallpaperPreview(): Modifier {
    val frame = LocalWallpaperFrame.current ?: return this
    val position = remember { mutableStateOf(IntOffset.Zero) }
    return onGloballyPositioned { position.value = it.positionInRoot().round() }.drawWithCache {
        onDrawBehind {
            drawImage(frame.image, dstOffset = -position.value, dstSize = frame.window)
        }
    }
}
