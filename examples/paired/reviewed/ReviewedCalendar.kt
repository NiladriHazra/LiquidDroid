package dev.liquiddroid.consumer

import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.liquiddroid.compose.LiquidCalendar
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * This app uses a default, unrestricted DatePickerState and a calendar-only design.
 * Retain the original picker for custom selectable dates or a required input mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewedCalendar(state: DatePickerState, modifier: Modifier = Modifier) {
    val utc = ZoneOffset.UTC
    val month = YearMonth.from(Instant.ofEpochMilli(state.displayedMonthMillis).atZone(utc))
    val date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(utc).toLocalDate() }
    // liquiddroid-id: settings.start
    LiquidCalendar(
        date = date ?: month.atDay(1),
        selectedDates = if (date == null) emptySet() else setOf(date),
        visibleMonth = month,
        minimumDate = LocalDate.of(state.yearRange.first, 1, 1),
        maximumDate = LocalDate.of(state.yearRange.last, 12, 31),
        onVisibleMonthChange = {
            state.displayedMonthMillis = it.atDay(1).atStartOfDay(utc).toInstant().toEpochMilli()
        },
        onDateChange = { state.selectedDateMillis = it.atStartOfDay(utc).toInstant().toEpochMilli() },
        modifier = modifier,
    )
}
