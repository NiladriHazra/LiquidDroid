package dev.liquiddroid.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDate

class ClockDateRowsTest {
    @Test fun changingLocaleDoesNotCompareEveryFormattedRow() {
        var calls = 0
        fun rows() = ClockDateRows(LocalDate.MIN, LocalDate.MAX) {
            calls++
            it.toString()
        }
        val original = rows()
        val updated = rows()
        assertNotEquals(original, updated)
        assertEquals(Int.MAX_VALUE, updated.labels.size)
        assertEquals(0, calls)
        assertEquals(LocalDate.MIN.plusDays(2_000_000_000L).toString(), updated.labels[2_000_000_000])
        assertEquals(1, calls)
    }

    @Test fun labelsSurviveDirectionChangesAndStayCorrectAfterEviction() {
        val first = LocalDate.of(2028, 2, 28)
        var calls = 0
        val rows = ClockDateRows(first, first.plusDays(100)) {
            calls++
            it.toString()
        }.labels
        assertEquals("2028-02-29", rows[1])
        assertEquals("2028-03-01", rows[2])
        assertEquals("2028-02-29", rows[1])
        assertEquals(2, calls)
        for (day in 3..100) assertEquals(first.plusDays(day.toLong()).toString(), rows[day])
        assertEquals("2028-02-29", rows[1])
    }

    @Test(expected = IndexOutOfBoundsException::class)
    fun indexOutsideAnInclusiveRangeCannotReadAnotherDay() {
        ClockDateRows(LocalDate.MAX, LocalDate.MAX) { it.toString() }.labels[1]
    }
}
