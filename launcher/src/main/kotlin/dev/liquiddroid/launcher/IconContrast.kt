package dev.liquiddroid.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.pow

// Sample only the decoded foreground on the icon worker. A bright or
// dark underprint can improve contrast without re-coloring app artwork.
internal enum class Foreground { Bright, Dark, Unknown }

private val channel = DoubleArray(256) {
    val c = it / 255.0
    if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
}

internal fun foregroundTone(pixels: IntArray): Foreground {
    var light = 0
    var dark = 0
    for (p in pixels) {
        if (p ushr 24 < 176) continue
        val y = .2126 * channel[p ushr 16 and 255] + .7152 * channel[p ushr 8 and 255] +
            .0722 * channel[p and 255]
        if (y >= .179) light++ else dark++
    }
    return when {
        light + dark == 0 -> Foreground.Unknown
        light >= dark -> Foreground.Bright
        else -> Foreground.Dark
    }
}

internal fun foregroundTone(bitmap: Bitmap): Foreground {
    // Use a bounded thumbnail across densities, not a copy the size of
    // the source drawable or a readback of the running display.
    val sample = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    val pixels = IntArray(24 * 24)
    sample.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (sample !== bitmap) sample.recycle()
    return foregroundTone(pixels)
}

@Composable
internal fun IconFace(
    shape: Shape, art: Artwork, treatment: IconTreatment, content: @Composable BoxScope.(Boolean) -> Unit
) {
    val frame = LocalWallpaperFrame.current
    val adaptive = !LocalStyle.current.solid && frame != null && art.symbol != null
    val original = treatment == IconTreatment.ColorGlass
    var bright by remember { mutableStateOf(false) }
    val location = if (!adaptive) Modifier else Modifier.onGloballyPositioned {
        val wall = requireNotNull(frame)
        val corner = it.positionInRoot()
        val width = wall.window.width.toFloat()
        val height = wall.window.height.toFloat()
        // Sample a cross-section of the material where the symbol lies.
        bright = wall.tones.darkText((corner.x + it.size.width / 2f) / width,
            (corner.y + it.size.height / 2f) / height, it.size.width * .7f / width)
    }
    val darkInk = adaptive && bright && !original
    val wash = when {
        !adaptive -> Color.Transparent
        !original && bright -> Color(0x48F9FAFF)
        !original -> Color(0x24132547)
        art.foreground == Foreground.Bright -> if (bright) Color(0xA00C1933) else Color(0x500C1933)
        art.foreground == Foreground.Dark -> if (bright) Color(0x5CFFFFFF) else Color(0xB0FFFFFF)
        else -> Color.Transparent
    }
    Box(Modifier.fillMaxSize().then(location).clip(shape)) {
        // Leave the curved rim, reflected source and press light untouched.
        // Keep the core treatment below the symbol and fade into the lens.
        if (wash.alpha > 0f) {
            val lift = remember(wash) {
                Brush.radialGradient(0f to wash, .62f to wash, 1f to wash.copy(alpha = 0f))
            }
            Canvas(Modifier.fillMaxSize()) { drawCircle(lift) }
        }
        content(darkInk)
    }
}
