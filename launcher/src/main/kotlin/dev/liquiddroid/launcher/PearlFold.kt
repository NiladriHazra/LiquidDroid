package dev.liquiddroid.launcher

import kotlin.math.pow

/**
 * Front edge from library/glass/src/gallery/pearl.wgsl, evaluated at the
 * original 390 × 844 scene coordinates after Wallpaper.kt's centre crop.
 * Both gallery exports use this geometry. Conversion is only needed when
 * the clock moves or changes size, never on a timer or on every frame.
 */
internal class PearlFold(width: Int, height: Int) {
    private val aspect = 390f / 844f
    private val span = .46f * .42f + aspect * .58f
    private val drawnHeight = maxOf(height.toFloat(), width / aspect)
    private val drawnWidth = drawnHeight * aspect
    private val centre = width * .5f
    private val top = (height - drawnHeight) * .5f

    init { require(width > 0 && height > 0) }

    private fun sheen(value: Float) = 2f.pow(-value * value)

    fun edge(screenY: Float): Float {
        val y = (screenY - top) / drawnHeight
        val t = ((y - .235f) / (.552f - .235f)).coerceIn(0f, 1f)
        val arc = .246f * sheen((y - .088f) * 5.16f) -
            .079f * sheen((y + .029f) * 23f) - .024f * t * t * (3f - 2f * t)
        return centre + (arc - .23f) / span * drawnWidth
    }
}
