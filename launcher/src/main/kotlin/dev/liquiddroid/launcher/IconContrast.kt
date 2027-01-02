package dev.liquiddroid.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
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

// Trim isolated shadow and antialias pixels. The color matrix below
// operates on encoded RGB, while the ink vote uses linear luminance.
internal data class IconLevels(
    val tone: Foreground = Foreground.Unknown, val low: Int = 0, val high: Int = 255, val median: Int = 128
)

internal fun iconLevels(pixels: IntArray): IconLevels {
    var light = 0
    var dark = 0
    val histogram = IntArray(256)
    for (p in pixels) {
        if (p ushr 24 < 176) continue
        val r = p ushr 16 and 255
        val g = p ushr 8 and 255
        val b = p and 255
        val y = .2126 * channel[r] + .7152 * channel[g] + .0722 * channel[b]
        if (y >= .179) light++ else dark++
        histogram[(213 * r + 715 * g + 72 * b) / 1000]++
    }
    if (light + dark == 0) return IconLevels()
    fun limit(indices: IntProgression, fraction: Int = 32): Int {
        var count = (light + dark) / fraction
        for (i in indices) {
            count -= histogram[i]
            if (count < 0) return i
        }
        return indices.last
    }
    return IconLevels(if (light >= dark) Foreground.Bright else Foreground.Dark,
        limit(0..255), limit(255 downTo 0), limit(0..255, 2))
}

internal fun iconLevels(bitmap: Bitmap): IconLevels {
    // Bounded work across densities. This runs once on the icon worker.
    val sample = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    val pixels = IntArray(24 * 24)
    sample.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (sample !== bitmap) sample.recycle()
    return iconLevels(pixels)
}

@Composable
internal fun IconFace(
    shape: Shape, art: Artwork, treatment: IconTreatment, content: @Composable BoxScope.(Boolean) -> Unit
) {
    val style = LocalStyle.current
    val frame = LocalWallpaperFrame.current
    val adaptive = !style.solid && frame != null && art.symbol != null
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
        !original -> Color(0x500A1830)
        art.foreground == Foreground.Bright -> {
            val snow = art.levels.median >= 208
            Color(0xff040c1a).copy(alpha = when {
                bright && snow -> .54f
                bright -> .82f
                snow -> .15f
                else -> .53f
            })
        }
        art.foreground == Foreground.Dark -> Color(0xfff8fcff).copy(alpha = if (bright) .56f else .83f)
        else -> Color.Transparent
    }
    // Preserve the mixed-grid isolation. Optical layers may share the
    // render pass with stock drawables that use Android's native mask.
    val glyph = if (!PortableLenses && !style.styling.full) Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    } else Modifier
    Box(Modifier.fillMaxSize().then(location).then(glyph).clip(shape)) {
        if (wash.alpha > 0f) {
            // A small inset keeps the optical rim and the touch light visible.
            val tint = remember(wash) {
                Brush.verticalGradient(listOf(wash.copy(alpha = wash.alpha * .94f), wash))
            }
            Box(Modifier.matchParentSize().padding(1.5.dp).background(tint, shape))
        }
        content(darkInk)
    }
}
