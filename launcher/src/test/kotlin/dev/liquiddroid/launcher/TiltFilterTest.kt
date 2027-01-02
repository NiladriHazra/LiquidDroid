package dev.liquiddroid.launcher

import org.junit.Assert.*
import org.junit.Test

class TiltFilterTest {
    @Test fun stationaryGravityBacksOffWithoutAnIdleFrameAndRespondsToMovement() {
        val sensor = TiltFilter()
        var elapsed = 0L
        var samples = 0
        while (elapsed < 6_000_000_000L) {
            assertFalse(sensor.accept(.02f * (samples % 2), 9f, elapsed))
            elapsed += sensor.periodUs * 1000L
            samples++
        }
        assertTrue(samples < 80)
        assertEquals(TiltFilter.STILL_US, sensor.periodUs)
        assertTrue(sensor.accept(2f, 8f, elapsed))
        assertEquals(TiltFilter.MOVING_US, sensor.periodUs)
        assertTrue(sensor.x > 0 && sensor.y < 0)
    }

    @Test fun noiseAndNonFiniteInputAreIgnoredAndMotionIsBounded() {
        val sensor = TiltFilter()
        assertFalse(sensor.accept(Float.NaN, 0f, 0))
        assertFalse(sensor.accept(0f, 0f, 1))
        assertFalse(sensor.accept(.01f, .01f, 2))
        assertTrue(sensor.accept(20f, -20f, 3))
        assertEquals(1f, sensor.x, 0f)
        assertEquals(-1f, sensor.y, 0f)
        assertTrue(sensor.accept(-20f, 20f, 4))
        assertTrue(sensor.x < 0f && sensor.y > 0f)
    }
}
