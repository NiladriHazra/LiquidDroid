package dev.liquiddroid.launcher

import android.graphics.Bitmap
import androidx.core.graphics.scale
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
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
    val tone: Foreground = Foreground.Unknown, val low: Int = 0, val high: Int = 255, val median: Int = 128,
    val highlight: Boolean = false, val background: Int = 0
)

internal data class InkRange(val scale: Float, val offset: Float)

// Keep secondary detail visible over the same backing as the dominant
// part of the mark. A wide range that reaches black on a dark wall, or
// white on a pale one, loses thin lines inside a layered glyph.
internal fun IconLevels.inkRange(dark: Boolean, tinted: Boolean): InkRange {
    val first = when {
        dark -> 10f
        tinted -> 146f
        else -> 120f
    }
    val last = if (dark) 115f else 252f
    val gain = ((last - first) / maxOf(high - low, 1)).coerceAtMost(3.8f)
    val midpoint = (high + low) * .5f
    val scale = if (dark == (median >= midpoint)) -gain else gain
    return InkRange(scale, (first + last) * .5f - midpoint * scale)
}

internal fun iconLevels(pixels: IntArray): IconLevels {
    var light = 0
    var dark = 0
    var highlights = 0
    val histogram = IntArray(256)
    for (p in pixels) {
        if (p ushr 24 < 176) continue
        val r = p ushr 16 and 255
        val g = p ushr 8 and 255
        val b = p and 255
        val y = .2126 * channel[r] + .7152 * channel[g] + .0722 * channel[b]
        if (y >= .179) light++ else dark++
        if (y >= .56) highlights++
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
        limit(0..255), limit(255 downTo 0), limit(0..255, 2), highlights * 2 > light + dark)
}

internal fun iconLevels(bitmap: Bitmap): IconLevels {
    // Bounded work across densities. This runs once on the icon worker.
    val sample = bitmap.scale(24, 24)
    val pixels = IntArray(24 * 24)
    sample.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (sample !== bitmap) sample.recycle()
    return iconLevels(pixels)
}

// Bound the range without changing the tint's hue. A custom color can
// be pure black or white, or nearly as bright as the backing itself.
internal fun Color.onIconPlate(light: Boolean): Color {
    val low = minOf(red, green, blue)
    val high = maxOf(red, green, blue)
    val gain = minOf(.91f, .28f / maxOf(.01f, high - low))
    fun tone(c: Float) = if (light) .06f + (c - low) * gain else 1f - (high - c) * gain
    return Color(tone(red), tone(green), tone(blue))
}

private fun IconLevels.underprint(bright: Boolean): Color {
    val source = Color(background)
    // Borrow the adaptive plate's hue without its brightness. In
    // particular a white adaptive background cannot lift a dark plate.
    return when (tone) {
        Foreground.Unknown -> Color.Transparent
        Foreground.Bright -> {
            val base = minOf(source.red, source.green, source.blue)
            fun lift(c: Float) = (c - base) * source.alpha * .085f
            val alpha = when {
                bright && highlight -> .57f
                bright -> .86f
                highlight -> .15f
                else -> .57f
            }
            Color(.024f + lift(source.red), .045f + lift(source.green), .082f + lift(source.blue), alpha)
        }
        Foreground.Dark -> {
            val base = maxOf(source.red, source.green, source.blue)
            fun cut(c: Float) = (base - c) * source.alpha * .065f
            Color(.98f - cut(source.red), .99f - cut(source.green), 1f - cut(source.blue),
                if (bright) .63f else .89f)
        }
    }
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
        !original && bright -> Color(0x58F9FAFF)
        !original -> Color(0x640A1830)
        else -> art.levels.underprint(bright)
    }
    // Preserve the mixed-grid isolation. Optical layers may share the
    // render pass with stock drawables that use Android's native mask.
    val glyph = if (!PortableLenses && !style.styling.full) Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    } else Modifier
    Box(Modifier.fillMaxSize().then(location).then(glyph).clip(shape)) {
        if (wash.alpha > 0f) {
            // Match the top light of the lens. Leave its outer highlight
            // unobstructed without drawing a second circular silhouette.
            val tint = remember(wash) {
                Brush.verticalGradient(0f to wash.copy(alpha = wash.alpha * .70f),
                    .33f to wash, .66f to wash, 1f to wash.copy(alpha = wash.alpha * .78f))
            }
            Box(Modifier.matchParentSize().padding(1.dp).background(tint, shape))
        }
        content(darkInk)
    }
}
