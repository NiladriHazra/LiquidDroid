package dev.liquiddroid.launcher

import kotlin.math.pow
import kotlin.math.roundToInt

internal const val ControlShade = .24f

/** Sample a five-point majority under the glyphs. Relative luminance
 * 0.179 is where white and black have the same contrast ratio. */
internal class CaptionTones(pixels: IntArray) {
    companion object {
        const val WIDTH = 40
        const val HEIGHT = 84
        private val linear = DoubleArray(256) {
            val c = it / 255.0
            if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
        }
    }

    // Control Center dims the wallpaper. Account for the scrim on the
    // wallpaper worker so captions need no bitmap reads as the panel moves.
    private fun samples(pixels: IntArray, transmission: Float) = BooleanArray(WIDTH * HEIGHT) { index ->
        val pixel = pixels[index]
        fun channel(shift: Int) = linear[(((pixel ushr shift) and 255) * transmission).roundToInt()]
        0.2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0) >= .179
    }
    private val normal = samples(pixels, 1f)
    private val shaded = samples(pixels, 1f - ControlShade)

    fun darkText(centerX: Float, centerY: Float, labelWidth: Float, controls: Boolean = false): Boolean {
        val bright = if (controls) shaded else normal
        val row = (centerY * HEIGHT).toInt().coerceIn(0, HEIGHT - 1) * WIDTH
        var count = 0
        for (i in -2..2) {
            val column = ((centerX + i * .18f * labelWidth) * WIDTH).toInt().coerceIn(0, WIDTH - 1)
            if (bright[row + column]) count++
        }
        return count >= 3
    }
}
