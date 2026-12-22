package dev.runedroid.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import io.github.neoruaa.glasmio.ui.GlasmioCalendarView
import io.github.neoruaa.glasmio.ui.GlasmioDatePicker
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Browse a month with inclusive day bounds. Pass [selectedDates] to display a caller-owned
 * set of highlights and toggle the tapped day in [onDateChange]. An empty set clears all
 * highlights. Leave [visibleMonth] null to let the calendar manage browsing.
 */
@Composable
public fun LiquidCalendar(
    date: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    minimumDate: LocalDate? = null,
    maximumDate: LocalDate? = null,
    locale: Locale = LocalLocale.current.platformLocale,
    firstDayOfWeek: DayOfWeek = WeekFields.of(locale).firstDayOfWeek,
    enabled: Boolean = true,
    visibleMonth: YearMonth? = null,
    onVisibleMonthChange: ((YearMonth) -> Unit)? = null,
    selectedDates: Set<LocalDate>? = null,
    decoration: (@Composable (LocalDate) -> Unit)? = null,
) {
    val request = selectionFeedback(selectedDates ?: setOf(date), enabled)
    GlasmioCalendarView(
        date = date,
        onDateChange = { day ->
            request(when {
                selectedDates == null -> setOf(day)
                day in selectedDates -> selectedDates - day
                else -> selectedDates + day
            })
            onDateChange(day)
        },
        modifier = modifier,
        minimumDate = minimumDate, maximumDate = maximumDate, locale = locale,
        firstDayOfWeek = firstDayOfWeek, enabled = enabled,
        visibleMonth = visibleMonth, onVisibleMonthChange = onVisibleMonthChange,
        selectedDates = selectedDates, decoration = decoration,
    )
}

/** Two wheels in the locale's month/year order. Both bounds include the specified month. */
@Composable
public fun LiquidMonthYearPicker(
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    minimumMonth: YearMonth? = null,
    maximumMonth: YearMonth? = null,
    locale: Locale = LocalLocale.current.platformLocale,
    enabled: Boolean = true,
) {
    GlasmioDatePicker(
        date = month.atDay(1).atStartOfDay(),
        onDateChange = { onMonthChange(YearMonth.from(it)) },
        modifier = modifier,
        mode = GlasmioDatePickerMode.YearAndMonth,
        minimumDate = minimumMonth?.atDay(1)?.atStartOfDay(),
        maximumDate = maximumMonth?.atDay(1)?.atStartOfDay(),
        locale = locale,
        enabled = enabled,
    )
}
