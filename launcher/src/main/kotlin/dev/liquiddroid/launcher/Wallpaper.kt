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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.Text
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
    val context = LocalContext.current
    val assets = context.assets
    val compact = remember(context) {
        val display = context.resources.displayMetrics
        // The half-resolution Pearl export is 585×1266. Avoid uploading a
        // three-megapixel texture to a small display or low-memory device.
        context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true ||
            maxOf(display.widthPixels, display.heightPixels) <= 1392
    }
    return key(file, miniature, compact) {
        produceState<Bitmap?>(null, assets) {
            value = withContext(Dispatchers.IO) {
                val options = BitmapFactory.Options().apply {
                    inSampleSize = when {
                        miniature -> 8
                        file == "lagoon.jpg" -> 1
                        PortableLenses || compact -> 2
                        else -> 1
                    }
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

internal fun backdrop(photo: Bitmap, sky: Sky, w: Int, h: Int): Bitmap {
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
    if (sky == Sky.Dusk || sky == Sky.Alpine || sky == Sky.Ink) paint.colorFilter = ColorMatrixColorFilter(tones)
    Canvas(image).apply {
        drawBitmap(photo, null, RectF(x, y, w - x, h - y), paint)
        // The two original Rune images reach the glass unchanged. Preserve
        // the selected photographic treatments on existing layouts.
        drawColor(when (sky) {
            Sky.Pearl, Sky.Midnight -> 0x00000000
            Sky.Ink -> 0x99000000.toInt()
            else -> 0x59000000
        })
    }
    return image
}

@Composable
internal fun rememberWallpaper(sky: Sky, window: IntSize, photo: Bitmap?): WallpaperFrame? {
    val wall by produceState<WallpaperFrame?>(null, sky, window, photo) {
        // Keep the last frame during decode so rapid changes never flash a blank surface.
        if (photo != null && window.width > 0 && window.height > 0) {
            value = withContext(Dispatchers.Default) {
                wallpaperFrame(sky, window, photo)
            }
        }
    }
    return wall
}

internal fun wallpaperFrame(sky: Sky, window: IntSize, photo: Bitmap): WallpaperFrame {
    // Like GalleryArtwork, keep the original and center-crop as it is drawn.
    // No full-size crop allocation, global dimming or intermediate upscale.
    val bitmap = if (!PortableLenses && (sky == Sky.Pearl || sky == Sky.Midnight)) photo else {
        // The portable shader samples a window-aligned, memory-bounded bitmap.
        val scale = (1120f / maxOf(window.width, window.height)).coerceAtMost(1f)
        backdrop(photo, sky, (window.width * scale).roundToInt().coerceAtLeast(1),
            (window.height * scale).roundToInt().coerceAtLeast(1))
    }
    val frame = WallpaperFrame(bitmap, window)
    bitmap.prepareToDraw()
    return frame
}

// Diagnostic only. Never selected outside the hosted fixture.
internal var paintProbe by mutableStateOf("stock")

internal fun Modifier.wallpaper(frame: WallpaperFrame?) = drawWithCache {
    onDrawBehind { if (frame != null) drawWallpaper(frame, IntOffset.Zero) }
}

private fun DrawScope.drawWallpaper(frame: WallpaperFrame, position: IntOffset) {
    clipRect {
        val q = when (paintProbe) {
            "nearest" -> androidx.compose.ui.graphics.FilterQuality.None
            "mip" -> androidx.compose.ui.graphics.FilterQuality.Medium
            else -> androidx.compose.ui.graphics.FilterQuality.Low
        }
        if (paintProbe == "flat") drawRect(Color(0xff9ba8bd))
        else drawImage(frame.image, dstOffset = frame.offset - position, dstSize = frame.size, filterQuality = q)
    }
}

internal class WallpaperFrame(val bitmap: Bitmap, val window: IntSize) {
    val image: ImageBitmap = bitmap.asImageBitmap()
    private val scale = maxOf(window.width.toFloat() / bitmap.width, window.height.toFloat() / bitmap.height)
    val size = IntSize((bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt())
    val offset = Alignment.Center.align(size, window, LayoutDirection.Ltr)

    // Downsample the visible crop once on the decode worker. Measuring a text
    // background never reads from the display, GPU, or another application.
    val tones = run {
        val thumb = createBitmap(CaptionTones.WIDTH, CaptionTones.HEIGHT)
        val dx = thumb.width.toFloat() / window.width
        val dy = thumb.height.toFloat() / window.height
        Canvas(thumb).drawBitmap(bitmap, null, RectF(offset.x * dx, offset.y * dy,
            (offset.x + size.width) * dx, (offset.y + size.height) * dy), Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels = IntArray(thumb.width * thumb.height)
        thumb.getPixels(pixels, 0, thumb.width, 0, 0, thumb.width, thumb.height)
        thumb.recycle()
        CaptionTones(pixels)
    }
}

internal val LocalWallpaperFrame = staticCompositionLocalOf<WallpaperFrame?> { null }

@Composable
internal fun Modifier.wallpaperPreview(): Modifier {
    val frame = LocalWallpaperFrame.current ?: return this
    val position = remember { mutableStateOf(IntOffset.Zero) }
    return onGloballyPositioned { position.value = it.positionInRoot().round() }.drawWithCache {
        onDrawBehind {
            drawWallpaper(frame, position.value)
        }
    }
}

// Keep Android's white system glyphs readable without staining the
// wallpaper sampled by a pane, a moving icon or the color picker.
@Composable
internal fun Modifier.systemBarShade(sky: Sky): Modifier {
    if (sky != Sky.Pearl) return this
    val density = LocalDensity.current
    val status = WindowInsets.statusBars.getTop(density).toFloat()
    val navigation = WindowInsets.navigationBars.getBottom(density).toFloat()
    return drawWithCache {
        val shade = Color.Black.copy(alpha = .52f)
        val top = Brush.verticalGradient(0f to shade, .58f to shade.copy(alpha = .35f),
            1f to Color.Transparent, endY = (status * 1.5f).coerceAtLeast(1f))
        val height = navigation * 1.4f
        val bottom = Brush.verticalGradient(listOf(Color.Transparent, shade),
            startY = size.height - height.coerceAtLeast(1f), endY = size.height)
        onDrawBehind {
            if (status > 0f) drawRect(top, size = Size(size.width, status * 1.5f))
            if (navigation > 0f) drawRect(bottom, topLeft = Offset(0f, size.height - height),
                size = Size(size.width, height))
        }
    }
}

/** One consistent foreground for the full label. Sample only the wallpaper
 * underneath it, and switch the shadow in the same frame as the lettering. */
@Composable
internal fun WallpaperText(
    text: String, fontSize: TextUnit, modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Medium, lineHeight: TextUnit = TextUnit.Unspecified,
    letterSpacing: TextUnit = TextUnit.Unspecified, maxLines: Int = 1,
    textAlign: TextAlign = TextAlign.Center
) {
    WallpaperInk { position, ink ->
        val shadow = with(LocalDensity.current) {
            Shadow(if (ink == Color.Black) Color.White.copy(alpha = .72f) else Color.Black.copy(alpha = .84f),
                Offset(0f, .6.dp.toPx()), 2.dp.toPx())
        }
        Text(text, modifier.then(position), color = ink,
            fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, style = TextStyle(shadow = shadow),
            maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = lineHeight, letterSpacing = letterSpacing)
    }
}

@Composable
internal fun WallpaperInk(content: @Composable (Modifier, Color) -> Unit) {
    val controls = LocalSurface.current == HomeSurface.Controls
    val frame = if (controls && (LocalStyle.current.solid || !usesGlass())) null else LocalWallpaperFrame.current
    val tones = frame?.tones
    var darkInk by remember(frame, controls) { mutableStateOf(false) }
    val position = if (frame == null || tones == null) Modifier else Modifier.onGloballyPositioned { coords ->
        val offset = coords.positionInRoot()
        val x = (offset.x + .5f * coords.size.width) / frame.window.width
        val y = (offset.y + .5f * coords.size.height) / frame.window.height
        if (x in 0f..1f && y in 0f..1f) {
            darkInk = tones.darkText(x, y, coords.size.width.toFloat() / frame.window.width, controls)
        }
    }
    content(position, if (darkInk) Color.Black else Color.White)
}
