package dev.liquiddroid.launcher

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.Assert.*
import org.junit.Test

class MotionTest {
    @Test fun offGridMatchesDirectRustIntegrator() {
        var positionError = 0.0
        var speedError = 0.0
        for (case in rustSpringCases) {
            val spring = BoundedSpring()
            spring.snap(case[0].toFloat())
            spring.retarget(case[2].toFloat(), case[3].toFloat(), case[1].toFloat())
            spring.advance(case[4])
            positionError = maxOf(positionError, abs(case[5] - spring.value))
            speedError = maxOf(speedError, abs(case[6] - spring.speed))
        }
        println("Rust cases=${rustSpringCases.size} maxPositionError=$positionError maxVelocityError=$speedError")
        assertTrue("Position error $positionError", positionError < .00001)
        assertTrue("Velocity error $speedError", speedError < .003)
    }

    @Test fun retargetCarriesVelocityAndRepeatDoesNotRestart() {
        val spring = BoundedSpring()
        spring.retarget(1f, .36f)
        spring.advance(.075)
        val rising = spring.speed
        val here = spring.value
        assertTrue(rising > 0f)
        spring.retarget(0f, .36f)
        assertEquals(rising, spring.speed, 0f)
        assertEquals(here, spring.value, 0f)
        spring.advance(.008)
        assertTrue("Direction should not snap backward", spring.value > here)
        spring.advance(.060)
        assertTrue(spring.speed < 0)
        repeat(50) {
            spring.retarget(0f, .36f)
            spring.advance(1.0 / 120)
        }
        assertFalse(spring.active)
        assertEquals(0f, spring.speed, 0f)
        assertEquals(0f, spring.value, 0f)
    }

    @Test fun equalPhysicalTimesAcrossRefreshRatesAndDroppedFrames() {
        fun run(hz: Int) = BoundedSpring().apply {
            snap(.34f)
            retarget(1f, .36f, 2.7f)
            repeat(hz / 10) { advance(1.0 / hz) }
            retarget(0f, .36f)
            repeat(hz / 10) { advance(1.0 / hz) }
        }
        val sixty = run(60)
        for (rate in listOf(10, 90, 120)) {
            val other = run(rate)
            assertEquals(sixty.value, other.value, .000001f)
            assertEquals(sixty.speed, other.speed, .00001f)
        }
    }

    @Test fun releaseScaleAndPauseAreBounded() {
        val spring = BoundedSpring()
        spring.snap(.007f)
        spring.retarget(1f, .36f, -6f)
        spring.advance(.004)
        assertEquals(0f, spring.value, 0f)
        spring.advance(.05)
        assertTrue(spring.value > 0f)
        spring.advance(3.0)
        assertFalse(spring.active)
        assertEquals(1f, spring.value, 0f)
        spring.retarget(0f, .36f, Float.NaN)
        spring.advance(.04, 0f)
        assertEquals(0f, spring.value, 0f)
        assertFalse(spring.active)
        spring.retarget(1f, .36f)
        spring.advance(.04, 2f)
        val other = BoundedSpring()
        other.retarget(1f, .36f)
        other.advance(.020)
        assertEquals(other.value, spring.value, 0f)
        spring.snap(.42f)
        spring.advance(.2)
        assertEquals(.42f, spring.value, 0f)
        assertFalse(spring.active)
    }

    @Test fun boundedSurfaceStopsBeforePreviousSpringTail() {
        val old = FloatSpringSpec(.93f, 445f, .001f)
        val previousNanos = old.getDurationNanos(0f, 1f, 0f)
        for (hz in listOf(60, 120)) {
            val sheet = BoundedSpring()
            sheet.retarget(1f, .36f)
            var ticks = 0
            while (sheet.active && ticks < hz) {
                sheet.advance(1.0 / hz)
                ticks++
            }
            assertFalse(sheet.active)
            val priorTicks = kotlin.math.ceil(previousNanos * 1e-9 * hz).toInt()
            println("Open from rest at ${hz}Hz, new=$ticks prior=$priorTicks ticks")
            assertTrue(ticks <= priorTicks)
        }
        if (System.getenv("LIQUID_HOME_BENCH") == "1") compareKernels(old)
    }

    // Optional host diagnostic, no timing assertions. Measure the position and velocity pair
    // the old Compose animation used. Exclude rendering and coroutine scheduling on both sides.
    private fun compareKernels(old: FloatSpringSpec) {
        val channel = BoundedSpring()
        val samples = 6_000
        val frames = 20
        val interval = 8_333_333L
        fun run(kernel: Boolean): Double {
            var sum = 0.0
            val start = System.nanoTime()
            repeat(samples) { sequence ->
                val velocity = (sequence % 31) * .09f
                if (kernel) {
                    channel.snap(0f)
                    channel.retarget(1f, .36f, velocity)
                }
                for (i in 1..frames) {
                    if (kernel) {
                        channel.advance(interval * 1e-9)
                        sum += channel.value + channel.speed
                    } else {
                        sum += old.getValueFromNanos(i * interval, 0f, 1f, velocity) +
                            old.getVelocityFromNanos(i * interval, 0f, 1f, velocity)
                    }
                }
            }
            val elapsed = System.nanoTime() - start
            assertTrue(sum.isFinite() && sum > 0)
            return elapsed.toDouble() / (samples * frames)
        }
        val fresh = mutableListOf<Double>()
        val prior = mutableListOf<Double>()
        repeat(14) { i ->
            val reverse = i % 2 == 0
            val first = run(reverse)
            val second = run(!reverse)
            if (i >= 5) {
                fresh += if (reverse) first else second
                prior += if (reverse) second else first
            }
        }
        println("Host ns/pair, median of nine, new=${fresh.sorted()[4]} previous=${prior.sorted()[4]}")
    }

    private class Frames : MonotonicFrameClock {
        private var callback: ((Long) -> Unit)? = null
        var count = 0
        val pending get() = callback != null
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = suspendCancellableCoroutine { result ->
            check(!pending) { "Parallel motion jobs" }
            callback = { result.resume(onFrame(it)) }
            result.invokeOnCancellation { callback = null }
            count++
        }
        fun frame(ms: Long) {
            val next = callback
            callback = null
            next?.invoke(ms * 1_000_000L)
        }
    }

    @Test fun editMovementResumesInPhaseThenStopsRequestingFrames() {
        for (hz in listOf(60, 120)) {
            val frames = Frames()
            val scope = CoroutineScope(Dispatchers.Unconfined + frames)
            try {
                val motion = EditMotion()
                val first = scope.launch { motion.play() }
                assertTrue(frames.pending)
                for (i in 0..hz / 4) frames.frame(i * 1000L / hz)
                val angles = (-4..23).map(motion::degrees)
                assertTrue(angles.max() > .5f && angles.min() < -.5f)
                assertTrue(angles.all { abs(it) <= 1.451f })
                first.cancel()
                assertFalse(frames.pending)
                val next = scope.launch { motion.play() }
                assertEquals("Another edit must not jump", angles, (-4..23).map(motion::degrees))
                for (i in 0..hz * 2) frames.frame(300L + i * 1000L / hz)
                assertTrue(next.isCompleted && !next.isCancelled)
                assertFalse(frames.pending)
                assertTrue((-4..23).all { motion.degrees(it) == 0f })
                val count = frames.count
                frames.frame(30_000)
                assertEquals(count, frames.count)
                val last = scope.launch { motion.play() }
                assertTrue(frames.pending)
                frames.frame(30_010)
                assertEquals(0f, motion.degrees(3), 0f)
                last.cancel()
                assertFalse(frames.pending)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test fun frameLoopSleepsAtRestAndCancelsOnTakeover() {
        val frames = Frames()
        val scale = object : MotionDurationScale { override var scaleFactor = 1f }
        val scope = CoroutineScope(Dispatchers.Unconfined + frames + scale)
        try {
            val motion = RuneMotion()
            motion.aim(scope, 0f, .36f)
            assertFalse(frames.pending)
            motion.aim(scope, 1f, .36f)
            frames.frame(0)
            frames.frame(67)
            assertTrue(motion.value in .1f.. .7f)
            val before = frames.count
            motion.aim(scope, 1f, .36f)
            motion.aim(scope, 0f, .36f)
            assertEquals(before, frames.count)
            motion.snap(.51f)
            assertFalse(frames.pending)
            frames.frame(88)
            assertEquals(.51f, motion.value, 0f)
            motion.aim(scope, 1f, .36f)
            repeat(60) { frames.frame(100L + it * 8L) }
            assertEquals(1f, motion.value, 0f)
            assertFalse(frames.pending)
            val stopped = frames.count
            repeat(240) { frames.frame(600L + it * 8L) }
            assertEquals(stopped, frames.count)
            motion.aim(scope, 0f, .225f, immediate = true)
            assertEquals(0f, motion.value, 0f)
            assertFalse(frames.pending)
            scale.scaleFactor = 0f
            motion.aim(scope, 1f, .155f)
            assertEquals(1f, motion.value, 0f)
            assertFalse(frames.pending)
            scale.scaleFactor = 1f
            motion.aim(scope, 0f, .225f)
            frames.frame(3000)
            scale.scaleFactor = 0f
            frames.frame(3016)
            assertFalse(frames.pending)
            assertEquals(0f, motion.value, 0f)
        } finally {
            scope.cancel()
        }
    }
}
