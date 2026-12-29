package dev.liquiddroid.launcher

import kotlin.math.abs

/**
 * The two Rust spring solutions are linear in initial displacement and speed.
 * Query absolute elapsed time, so frame rate and skipped samples don't accumulate error.
 * Both ends here are physical stops. An opacity cannot overshoot past zero or one.
 */
internal class BoundedSpring {
    var value = 0f
        private set
    var speed = 0f
        private set
    var target = 0f
        private set
    val active get() = value != target || speed != 0f
    private var offset = 0f
    private var normalizedSpeed = 0f
    private var response = 1f
    private var elapsed = 0.0

    fun snap(next: Float) {
        target = next.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: target
        value = target
        speed = 0f
    }

    fun retarget(next: Float, seconds: Float, release: Float? = null) {
        if (!next.isFinite()) return
        val end = next.coerceIn(0f, 1f)
        if (!seconds.isFinite() || seconds <= 0f) {
            snap(end)
            return
        }
        if (end == target && release == null && (response == seconds || !active)) return
        target = end
        response = seconds.coerceIn(.04f, 2f)
        if (release != null) speed = if (release.isFinite()) release.coerceIn(-6000f, 6000f) else 0f
        if ((value == 0f && speed < 0f) || (value == 1f && speed > 0f)) speed = 0f
        offset = value - target
        normalizedSpeed = speed * response
        elapsed = 0.0
    }

    fun advance(seconds: Double, scale: Float = 1f) {
        if (!active) return
        if (scale <= 0f || !scale.isFinite() || seconds > 2.0) {
            snap(target)
            return
        }
        if (seconds <= 0.0 || !seconds.isFinite()) return
        elapsed += seconds / scale
        val phase = (elapsed * PHASE_SAMPLES / response).toFloat()
        val index = phase.toInt()
        if (index >= springBasis.size / 4 - 1) {
            snap(target)
            return
        }

        // A cubic Hermite segment gives position and its derivative together.
        val i = index * 4
        val t = phase - index
        val y0 = offset * springBasis[i] + normalizedSpeed * springBasis[i + 2]
        val y1 = offset * springBasis[i + 4] + normalizedSpeed * springBasis[i + 6]
        val m0 = (offset * springBasis[i + 1] + normalizedSpeed * springBasis[i + 3]) / PHASE_SAMPLES
        val m1 = (offset * springBasis[i + 5] + normalizedSpeed * springBasis[i + 7]) / PHASE_SAMPLES
        val a = 2f * (y0 - y1) + m0 + m1
        val b = 3f * (y1 - y0) - 2f * m0 - m1
        val y = y0 + t * (m0 + t * (b + t * a))
        value = target + y
        speed = (m0 + t * (2f * b + 3f * t * a)) * PHASE_SAMPLES / response
        when {
            (target == 1f && value >= 1f) || (target == 0f && value <= 0f) ||
                (abs(y) < .0001f && abs(speed) < .001f) -> snap(target)
            value !in 0f..1f -> {
                // A fast reversal reached the opposite stop before turning around.
                value = value.coerceIn(0f, 1f)
                retarget(target, response, 0f)
            }
        }
    }
}
