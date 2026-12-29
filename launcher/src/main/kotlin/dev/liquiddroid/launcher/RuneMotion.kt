package dev.liquiddroid.launcher

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One UI-thread frame loop per moving property. Retargets reuse the loop and its clock. */
@Stable
internal class RuneMotion {
    private val spring = BoundedSpring()
    private var running: Job? = null
    val target get() = spring.target
    var value by mutableFloatStateOf(0f)
        private set

    fun snap(next: Float) {
        running?.cancel()
        running = null
        spring.snap(next)
        value = spring.value
    }

    fun finish() = snap(spring.target)

    fun aim(
        scope: CoroutineScope, target: Float, response: Float,
        release: Float? = null, immediate: Boolean = false
    ) {
        val scale = scope.coroutineContext[MotionDurationScale]
        if (immediate || scale?.scaleFactor == 0f) {
            snap(target)
            return
        }
        spring.retarget(target, response, release)
        if (!spring.active) {
            finish()
            return
        }
        if (running?.isActive == true) return
        running = scope.launch {
            var previous = withFrameNanos { it }
            while (spring.active) {
                val now = withFrameNanos { it }
                spring.advance((now - previous) * 1e-9, scale?.scaleFactor ?: 1f)
                value = spring.value
                previous = now
            }
        }
    }
}
