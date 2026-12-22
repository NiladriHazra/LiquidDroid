package dev.runedroid.compose

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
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
    require(minimumDate == null || maximumDate == null || minimumDate <= maximumDate) {
        "Calendar bounds must be ordered."
    }
    val first = minimumDate ?: LocalDate.MIN
    val last = maximumDate ?: LocalDate.MAX
    val firstMonth = YearMonth.from(first)
    val lastMonth = YearMonth.from(last)
    val selected = date.coerceIn(first, last)
    val selectedMonth = YearMonth.from(selected)
    var browsed by rememberSaveable(selectedMonth, firstMonth, lastMonth) { mutableStateOf(selectedMonth) }
    val month = (visibleMonth ?: browsed).coerceIn(firstMonth, lastMonth)
    var choosingMonth by rememberSaveable(enabled) { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    val requestMonth = selectionFeedback(month, enabled)
    val requestDay = selectionFeedback(selected, enabled)

    // Ranges can change several highlights together. Tick once when the new set is committed.
    var pending by remember { mutableStateOf<Set<LocalDate>?>(null) }
    pending?.let { before ->
        SideEffect {
            pending = null
            if (enabled && selectedDates != null && selectedDates != before) {
                feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
        }
    }
    fun browse(next: YearMonth, fromWheel: Boolean = false) {
        if (!enabled || next == month || next !in firstMonth..lastMonth) return
        if (!fromWheel) requestMonth(next)
        if (visibleMonth == null) browsed = next
        onVisibleMonthChange?.invoke(next)
    }

    Column(modifier.fillMaxWidth()) {
        CalendarHeader(
            month, firstMonth, lastMonth, locale, enabled, choosingMonth,
            onToggle = feedbackClick(enabled) { choosingMonth = !choosingMonth },
            onBrowse = { browse(it) },
        )
        if (choosingMonth) {
            // The wheel owns its detents. Do not also emit a navigation tick.
            LiquidMonthYearPicker(
                month, { browse(it, fromWheel = true) }, Modifier.fillMaxWidth(),
                minimumMonth = minimumDate?.let { YearMonth.from(it) },
                maximumMonth = maximumDate?.let { YearMonth.from(it) },
                locale = locale, enabled = enabled,
            )
        } else {
            CalendarMonths(
                month, first, last, locale, firstDayOfWeek, enabled,
                selected, selectedDates, decoration, onBrowse = { browse(it) },
            ) { day ->
                if (selectedDates == null) requestDay(day) else pending = selectedDates
                onDateChange(day)
            }
        }
    }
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
    val request = selectionFeedback(month, enabled, HapticFeedbackType.SegmentFrequentTick)
    val wheel = modifier.wheelDetents(enabled)
    DeferWheelTick {
        GlasmioDatePicker(
            date = month.atDay(1).atStartOfDay(),
            onDateChange = {
                val next = YearMonth.from(it)
                request(next)
                onMonthChange(next)
            },
            modifier = wheel,
            mode = GlasmioDatePickerMode.YearAndMonth,
            minimumDate = minimumMonth?.atDay(1)?.atStartOfDay(),
            maximumDate = maximumMonth?.atDay(1)?.atStartOfDay(),
            locale = locale,
            enabled = enabled,
        )
    }
}
