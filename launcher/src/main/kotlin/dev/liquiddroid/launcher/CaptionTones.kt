package dev.liquiddroid.launcher

import kotlin.math.pow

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

    private val bright = BooleanArray(WIDTH * HEIGHT) { index ->
        val pixel = pixels[index]
        0.2126 * linear[(pixel ushr 16) and 255] + .7152 * linear[(pixel ushr 8) and 255] +
            .0722 * linear[pixel and 255] >= .179
    }

    fun darkText(centerX: Float, centerY: Float, labelWidth: Float): Boolean {
        val row = (centerY * HEIGHT).toInt().coerceIn(0, HEIGHT - 1) * WIDTH
        var count = 0
        for (i in -2..2) {
            val column = ((centerX + i * .18f * labelWidth) * WIDTH).toInt().coerceIn(0, WIDTH - 1)
            if (bright[row + column]) count++
        }
        return count >= 3
    }
}
