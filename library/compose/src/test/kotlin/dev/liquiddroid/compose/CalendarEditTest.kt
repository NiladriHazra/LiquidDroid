package dev.liquiddroid.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarEditTest {
    private val first = LocalDate.of(2028, 2, 29)
    private val next = first.plusDays(1)

    @Test fun unchangedSelectionDoesNotTriggerAConfirmation() {
        val edit = CalendarEdit(setOf(first), next)
        assertFalse(edit.changed(setOf(first)))
    }

    @Test fun inPlaceUpdatesAreDetectedEvenIfTheSizeStaysTheSame() {
        val selected = mutableSetOf(first)
        val edit = CalendarEdit(selected, next)
        selected.remove(first)
        selected.add(next)
        assertTrue(edit.changed(selected))
    }

    @Test fun resettingARangeCanKeepTheTappedDayHighlighted() {
        val edit = CalendarEdit(setOf(first, next), next)
        assertTrue(edit.changed(setOf(next)))
    }
}
