package dev.liquiddroid.launcher

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader.TileMode.CLAMP
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class Spectrum(
    val night: Int, val blue: Int, val deep: Int, val water: Int, val ice: Int, val haze: Int
)
private fun Sky.spectrum() = when (this) {
    Sky.Lagoon -> Spectrum(0x030F3C, 0x387AFF, 0x0F399D, 0x00C7BA, 0x9BF9ED, 0xA9CAEA)
    Sky.Alpine -> Spectrum(0x04252C, 0x0096AD, 0x036964, 0x46BC76, 0xE3FFAF, 0xA9E9DF)
    Sky.Dusk -> Spectrum(0x340F43, 0x975BEB, 0x55289A, 0xF26367, 0xFFDC94, 0xEBB6CC)
    Sky.Ink -> Spectrum(0x090C13, 0x6B7C95, 0x253043, 0x858E9F, 0xEAF2FF, 0xC6CCD0)
}

// All paths are original. A single raster holds the optics input and the visible wallpaper.
// Soft, out-of-focus fields alternate with sharply focused edges that make refraction visible.
private fun paintSky(sky: Sky, w: Int, h: Int): Bitmap {
    val (night, blue, deep, water, ice, haze) = sky.spectrum()
    val image = createBitmap(w, h)
    val canvas = Canvas(image)
    canvas.scale(w / 400f, h / 860f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun rgb(c: Int) = c or Color.BLACK
    fun line(x: Float, y: Float, a: Float, b: Float, vararg colors: Int) =
        LinearGradient(x, y, a, b, colors.map(::rgb).toIntArray(), null, CLAMP)
    fun glow(x: Float, y: Float, radius: Float, c: Int, opacity: Int) {
        paint.shader = RadialGradient(x, y, radius, intArrayOf(c or (opacity shl 24),
            c or ((opacity / 2) shl 24), c), floatArrayOf(0f, .41f, 1f), CLAMP)
        canvas.drawRect(-4f, -4f, 404f, 864f, paint)
    }
    fun shape(path: Path, gradient: LinearGradient, blur: Float = 0f, opacity: Int = 255) {
        paint.shader = gradient
        paint.alpha = opacity
        if (blur > 0f) paint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(path, paint)
        paint.maskFilter = null
        paint.alpha = 255
    }
    paint.shader = line(50f, -50f, 275f, 875f, deep, night, deep, blue, night)
    canvas.drawPaint(paint)
    glow(366f, 267f, 229f, blue, 193)
    val swell = Path().apply {
        moveTo(-40f, -40f)
        lineTo(277f, -40f)
        cubicTo(181f, 117f, 79f, 281f, 392f, 394f)
        cubicTo(480f, 427f, 442f, 651f, 344f, 847f)
        lineTo(-55f, 935f)
        close()
    }
    shape(swell, line(268f, 16f, 130f, 825f, night, haze, blue, haze, deep), 22f)
    shape(swell, line(300f, -40f, 44f, 720f, deep, water, haze, deep), 1f, 117)
    glow(10f, 193f, 218f, ice, 148)
    val sail = Path().apply {
        moveTo(336f, -68f)
        cubicTo(261f, 113f, 176f, 236f, 405f, 409f)
        lineTo(485f, 384f)
        lineTo(466f, -51f)
        close()
    }
    shape(sail, line(210f, 107f, 475f, 225f, haze, blue, deep, night), 15f, 185)
    shape(sail, line(216f, 62f, 435f, 155f, blue, deep, night), 1.4f, 158)
    glow(273f, 274f, 122f, blue, 180)
    val wave = Path().apply {
        moveTo(-42f, 301f)
        cubicTo(233f, 370f, 288f, 513f, 187f, 687f)
        cubicTo(91f, 858f, 359f, 789f, 453f, 709f)
        lineTo(453f, 958f)
        lineTo(-42f, 930f)
        close()
    }
    shape(wave, line(144f, 319f, 12f, 762f, ice, water, deep), 31f)
    shape(wave, line(38f, 336f, 184f, 817f, water, deep, night), .6f, 205)
    glow(45f, 527f, 163f, water, 193)
    val curl = Path().apply {
        moveTo(-73f, 384f)
        cubicTo(87f, 392f, 270f, 597f, 147f, 705f)
        cubicTo(75f, 766f, 95f, 836f, 291f, 917f)
        lineTo(-100f, 969f)
        close()
    }
    shape(curl, line(116f, 370f, 13f, 876f, deep, water, blue, night), 17f)
    shape(curl, line(126f, 352f, 24f, 855f, deep, water, night), 1.3f, 143)
    glow(252f, 671f, 167f, ice, 139)
    val tide = Path().apply {
        moveTo(-75f, 845f)
        cubicTo(167f, 803f, 237f, 577f, 490f, 475f)
        lineTo(490f, 921f)
        lineTo(-75f, 921f)
        close()
    }
    shape(tide, line(256f, 622f, 373f, 799f, haze, water, blue, night), 16f, 176)
    shape(tide, line(244f, 620f, 395f, 799f, deep, water, deep, night), 1.2f, 198)
    glow(118f, 813f, 163f, blue, 206)
    glow(297f, 747f, 76f, ice, 117)
    glow(200f, -86f, 337f, night, 155)
    return image
}

@Composable
internal fun rememberWallpaper(sky: Sky, window: IntSize): Bitmap? {
    val wall by produceState<Bitmap?>(null, sky, window) {
        if (window.width > 0 && window.height > 0) {
            value = withContext(Dispatchers.Default) {
                val scale = (1120f / window.height).coerceAtMost(1f)
                paintSky(sky, (window.width * scale).roundToInt().coerceIn(1, 1120),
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
