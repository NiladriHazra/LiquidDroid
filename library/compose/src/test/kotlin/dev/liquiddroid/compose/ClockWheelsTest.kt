package dev.liquiddroid.compose

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

class ClockWheelsTest {
    @Test fun selectingAnotherDayRecomputesTheAvailableTimesAcrossLeapDay() {
        val start = LocalDateTime.of(2028, 2, 28, 19, 2)
        val end = LocalDateTime.of(2028, 3, 1, 9, 23)
        val range = ClockBounds(start, end, 15)
        val leapDay = start.toLocalDate().plusDays(1)
        assertEquals(start.withMinute(15), range.select(start.minusDays(1)))
        assertEquals(leapDay.atTime(12, 0), range.select(leapDay.atTime(12, 0)))
        assertEquals(end.withMinute(15), range.select(end.plusDays(1)))
        assertEquals(listOf(15, 30, 45), range.day(start.toLocalDate()).minutes(19))
        assertEquals(listOf(0, 15, 30, 45), range.day(leapDay).minutes(19))
        assertEquals(listOf(0, 15), range.day(end.toLocalDate()).minutes(9))
    }

    @Test fun roundingAtMidnightCannotRollTheSelectedDate() {
        val day = LocalDate.of(2026, 12, 31)
        val range = ClockBounds(null, null, 5)
        assertEquals(day.atTime(23, 55), range.select(day.atTime(LocalTime.MAX)))
        assertEquals(day.plusDays(1).atStartOfDay(), range.select(day.plusDays(1).atStartOfDay()))
        assertEquals(day.atTime(7, 10), range.select(day.atTime(7, 12, 30)))
        assertEquals(day.atTime(7, 15), range.select(day.atTime(7, 12, 30, 1)))
    }

    @Test fun anUnalignedShortWindowPreservesTheOnlyValidChoice() {
        val first = LocalDateTime.of(2026, 12, 31, 23, 55, 0, 1)
        val last = first.withMinute(59)
        val range = ClockBounds(first, last, 5)
        assertEquals(first, range.select(last))
        assertEquals(listOf(55), range.day(first.toLocalDate()).minutes(23))
    }

    @Test fun numericFieldsUseLocalDigitsAndNoonAndMidnightUseTwelve() {
        val us = ClockNumerals(Locale.US)
        assertEquals("12", us.hour(0, is24Hour = false))
        assertEquals("12", us.hour(12, is24Hour = false))
        assertEquals("1", us.hour(13, is24Hour = false))
        assertEquals("13", us.hour(13, is24Hour = true))
        assertEquals("07", us.minutes[7])
        val arabic = ClockNumerals(Locale.forLanguageTag("ar-EG-u-nu-arab"))
        assertEquals("٠٧", arabic.minutes[7])
        assertEquals("١٢", arabic.hour(0, is24Hour = false))
    }

    @Test(expected = IllegalArgumentException::class)
    fun partialHourStepsAreRejected() {
        ClockBounds(null, null, 7)
    }

    @Test(expected = IllegalArgumentException::class)
    fun reversedBoundsAreRejected() {
        ClockBounds(LocalDateTime.MAX, LocalDateTime.MIN, 1)
    }
}
