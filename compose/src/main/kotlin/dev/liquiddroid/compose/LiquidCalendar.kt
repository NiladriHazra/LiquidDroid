package dev.liquiddroid.compose

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import io.github.neoruaa.glasmio.ui.GlasmioDatePicker as GlassDatePicker
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerMode as GlassDatePickerMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

internal class CalendarEdit(private val before: Set<LocalDate>, private val day: LocalDate) {
    private val count = before.size
    private val highlighted = day in before

    fun changed(selected: Set<LocalDate>): Boolean =
        selected.size != count || (day in selected) != highlighted || selected != before
}

// Keep the pending edit separate from the month grid. Clearing a tick should
// never recompose every date. A state-backed mutable set can retain its identity.
@Composable
private fun CalendarFeedback(
    pending: MutableState<CalendarEdit?>, selected: Set<LocalDate>?, enabled: Boolean,
) {
    val edit = pending.value ?: return
    val feedback = LocalHapticFeedback.current
    SideEffect {
        pending.value = null
        if (enabled && selected != null && edit.changed(selected)) {
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
}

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
    val requestMonth = selectionFeedback(month, enabled)
    val requestDay = selectionFeedback(selected, enabled)

    // Ranges can change several highlights together. Tick once when the new set is committed.
    val pending = remember { mutableStateOf<CalendarEdit?>(null) }
    CalendarFeedback(pending, selectedDates, enabled)
    fun browse(next: YearMonth, fromWheel: Boolean = false) {
        if (!enabled || next == month || next !in firstMonth..lastMonth) return
        if (!fromWheel) requestMonth(next)
        if (visibleMonth == null) browsed = next
        onVisibleMonthChange?.invoke(next)
    }

    Column(modifier.fillMaxWidth().animateContentSize(animationSpec = tween(220))) {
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
                if (selectedDates == null) requestDay(day) else pending.value = CalendarEdit(selectedDates, day)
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
        GlassDatePicker(
            date = month.atDay(1).atStartOfDay(),
            onDateChange = {
                val next = YearMonth.from(it)
                request(next)
                onMonthChange(next)
            },
            modifier = wheel,
            mode = GlassDatePickerMode.YearAndMonth,
            minimumDate = minimumMonth?.atDay(1)?.atStartOfDay(),
            maximumDate = maximumMonth?.atDay(1)?.atStartOfDay(),
            locale = locale,
            enabled = enabled,
        )
    }
}
