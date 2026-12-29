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

// Decode one working image for the selected wallpaper. Only the settings screen
// asks for other sources, at thumbnail resolution. Never substitute a different scene.
@Composable
internal fun rememberPhoto(file: String, miniature: Boolean = false): Bitmap? {
    val assets = LocalContext.current.assets
    return key(file, miniature) {
        produceState<Bitmap?>(null, assets) {
            value = withContext(Dispatchers.IO) {
                val options = BitmapFactory.Options().apply {
                    inSampleSize = if (miniature) 8 else if (file == "lagoon.jpg") 1 else 2
                }
                try {
                    assets.open(file).use { BitmapFactory.decodeStream(it, null, options) }
                } catch (_: java.io.IOException) {
                    null
                }
            }
        }.value
    }
}

private fun backdrop(photo: Bitmap, sky: Sky, w: Int, h: Int): Bitmap {
    val image = createBitmap(w, h)
    val scale = maxOf(w.toFloat() / photo.width, h.toFloat() / photo.height)
    val x = (w - photo.width * scale) / 2f
    val y = (h - photo.height * scale) / 2f
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val tones = ColorMatrix()
    when (sky) {
        Sky.Pearl, Sky.Midnight, Sky.Lagoon -> Unit
        Sky.Dusk -> tones.setScale(1.08f, .74f, .86f, 1f)
        Sky.Alpine -> tones.setScale(.68f, .98f, .88f, 1f)
        Sky.Ink -> tones.setSaturation(.06f)
    }
    paint.colorFilter = ColorMatrixColorFilter(tones)
    Canvas(image).apply {
        drawBitmap(photo, null, RectF(x, y, w - x, h - y), paint)
        // Neutral attenuation behind white labels, including bright water and sand.
        drawColor(when (sky) {
            Sky.Midnight -> 0x08000000
            Sky.Ink -> 0x99000000.toInt()
            else -> 0x59000000
        })
    }
    return image
}

@Composable
internal fun rememberWallpaper(sky: Sky, window: IntSize, photo: Bitmap?): Bitmap? {
    val wall by produceState<Bitmap?>(null, sky, window, photo) {
        // Keep the last frame during decode so rapid changes never flash a blank surface.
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
