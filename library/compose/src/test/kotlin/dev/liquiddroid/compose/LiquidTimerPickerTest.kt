package dev.liquiddroid.compose

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

class LiquidTimerPickerTest {
    @Test fun wholeSecondSelectionStaysWithinOneDay() {
        assertEquals(0, Duration.ofNanos(-1).timerSeconds())
        assertEquals(1, Duration.ofMillis(1_999).timerSeconds())
        assertEquals(86_399, Duration.ofDays(1).timerSeconds())
        assertEquals(86_399, Duration.ofSeconds(Long.MAX_VALUE).timerSeconds())
    }

    @Test fun changingOneWheelDoesNotCarryOrBorrow() {
        val last = 86_399
        assertEquals(59 * 60 + 59, replaceTimerRow(last, 0, 0))
        assertEquals(23 * 3600 + 59, replaceTimerRow(last, 1, 0))
        assertEquals(23 * 3600 + 59 * 60, replaceTimerRow(last, 2, 0))
    }

    @Test fun editsSettlingTogetherMergeInEitherOrder() {
        val start = 90
        val hoursFirst = replaceTimerRow(replaceTimerRow(start, 0, 4), 2, 8)
        val secondsFirst = replaceTimerRow(replaceTimerRow(start, 2, 8), 0, 4)
        assertEquals(4 * 3600 + 60 + 8, hoursFirst)
        assertEquals(hoursFirst, secondsFirst)
        assertEquals(4 * 3600 + 37 * 60 + 8, replaceTimerRow(hoursFirst, 1, 37))
    }
}
