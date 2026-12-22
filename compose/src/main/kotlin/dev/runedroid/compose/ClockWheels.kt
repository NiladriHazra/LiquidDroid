package dev.runedroid.compose

import android.icu.text.DateTimePatternGenerator
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

/** Work in whole minute steps, including fractional limits at the edges of the day. */
internal class ClockBounds(
    private val minimum: LocalDateTime?,
    private val maximum: LocalDateTime?,
    private val interval: Int,
) {
    init {
        require(interval in 1..30 && 60 % interval == 0) { "Minute interval must divide 60 and be in 1..30." }
        require(minimum == null || maximum == null || minimum <= maximum) { "Clock bounds must be ordered." }
    }

    private val step = interval * 60_000_000_000L

    fun day(value: LocalDate): DaySteps {
        val date = value.coerceIn(minimum?.toLocalDate() ?: LocalDate.MIN, maximum?.toLocalDate() ?: LocalDate.MAX)
        val start = if (minimum?.toLocalDate() == date) minimum.toLocalTime() else LocalTime.MIN
        val end = if (maximum?.toLocalDate() == date) maximum.toLocalTime() else LocalTime.MAX
        val first = (start.toNanoOfDay() + step - 1) / step
        val last = end.toNanoOfDay() / step
        // A range shorter than the step can have no aligned time. Keep its exact start selectable.
        return if (first > last) DaySteps(date, start, start, interval)
        else DaySteps(date, LocalTime.ofNanoOfDay(first * step), LocalTime.ofNanoOfDay(last * step), interval)
    }

    fun select(value: LocalDateTime): LocalDateTime {
        val bounded = value.coerceIn(minimum ?: LocalDateTime.MIN, maximum ?: LocalDateTime.MAX)
        return day(bounded.toLocalDate()).nearest(bounded.toLocalTime())
    }

    fun displayDays(anchor: LocalDate): ClosedRange<LocalDate> {
        val first = minimum?.toLocalDate() ?: LocalDate.of((anchor.year - 100).coerceAtLeast(LocalDate.MIN.year), 1, 1)
        val last = maximum?.toLocalDate() ?: LocalDate.of((anchor.year + 100).coerceAtMost(LocalDate.MAX.year), 12, 31)
        return first..last
    }
}

internal data class DaySteps(val date: LocalDate, val start: LocalTime, val end: LocalTime, val interval: Int) {
    fun nearest(time: LocalTime): LocalDateTime {
        if (start == end) return date.atTime(start)
        val step = interval * 60_000_000_000L
        val rounded = (time.toNanoOfDay() + (step - 1) / 2) / step * step
        return date.atTime(LocalTime.ofNanoOfDay(rounded.coerceIn(start.toNanoOfDay(), end.toNanoOfDay())))
    }

    fun minutes(hour: Int): List<Int> {
        val first = if (hour == start.hour) start.minute else 0
        val last = if (hour == end.hour) end.minute else 59
        return (first..last step interval).toList()
    }
}

/** Keep locale-sensitive digits separate from Android's localized field names. */
internal class ClockNumerals(locale: Locale) {
    private val hours = NumberFormat.getIntegerInstance(locale).let { digits -> (0..23).map { digits.format(it) } }
    val minutes = NumberFormat.getIntegerInstance(locale).let { digits ->
        digits.minimumIntegerDigits = 2
        (0..59).map { digits.format(it) }
    }

    fun hour(value: Int, is24Hour: Boolean): String = hours[if (is24Hour) value else (value + 11) % 12 + 1]
}

private class ClockLabels(locale: Locale) {
    val numbers = ClockNumerals(locale)
    private val generator = DateTimePatternGenerator.getInstance(ULocale.forLocale(locale))
    val hour = generator.getAppendItemName(DateTimePatternGenerator.HOUR)
    val minute = generator.getAppendItemName(DateTimePatternGenerator.MINUTE)
    val period = generator.getAppendItemName(DateTimePatternGenerator.DAYPERIOD)
    val day = generator.getAppendItemName(DateTimePatternGenerator.DAY)
    val periodFirst = DateFormat.getBestDateTimePattern(locale, "hm").trimStart().startsWith('a')
    val periodNames = DateTimeFormatter.ofPattern("a", locale).let { formatter ->
        listOf(LocalTime.MIDNIGHT, LocalTime.NOON).map { time ->
            val name = formatter.format(time)
            if (locale.language == "en") name.replace(".", "").uppercase(locale) else name
        }
    }
    val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern(
        DateFormat.getBestDateTimePattern(locale, "MMMEd"), locale,
    ).withDecimalStyle(DecimalStyle.of(locale))
    val today: String = RelativeDateTimeFormatter.getInstance(locale)
        .format(RelativeDateTimeFormatter.Direction.THIS, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

// Only format visible rows. A default 201-year range must never materialize thousands of labels.
private class DateRows(
    val first: LocalDate,
    last: LocalDate,
    private val labels: ClockLabels,
    private val today: LocalDate,
) : AbstractList<String>() {
    override val size = (last.toEpochDay() - first.toEpochDay() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    override fun get(index: Int): String {
        val day = first.plusDays(index.toLong())
        return if (day == today) labels.today else labels.dayFormat.format(day)
    }
}

private enum class ClockField { Date, Hour, Minute, Period }

private data class ClockColumn(
    val field: ClockField,
    val component: GlassWheelColumn,
    val apply: (LocalDateTime, Int) -> LocalDateTime,
)

private fun clockColumns(
    selected: LocalDateTime,
    day: DaySteps,
    labels: ClockLabels,
    is24Hour: Boolean,
    dates: DateRows?,
): List<ClockColumn> = buildList {
    if (dates != null) {
        val row = (day.date.toEpochDay() - dates.first.toEpochDay()).toInt()
        add(ClockColumn(ClockField.Date, GlassWheelColumn(dates, row, labels.day, if (is24Hour) 181f else 142f)) { v, i ->
            dates.first.plusDays(i.toLong()).atTime(v.toLocalTime())
        })
    }
    val hours = day.start.hour..day.end.hour
    val half = selected.hour / 12
    val hourRows = if (is24Hour) hours.toList()
    else (1..12).map { it % 12 + 12 * half }.filter { it in hours }
    val minuteRows = day.minutes(selected.hour)
    val hourWeight = when {
        dates != null -> if (is24Hour) 62f else 54f
        is24Hour -> 1f
        labels.periodFirst -> 58f
        else -> 121f
    }
    val minuteWeight = when {
        dates != null -> if (is24Hour) 67f else 42f
        is24Hour -> 1f
        labels.periodFirst -> 121f
        else -> 58f
    }
    val period = if (is24Hour) null else {
        val choices = day.start.hour / 12..day.end.hour / 12
        val wheel = GlassWheelColumn(
            choices.map { labels.periodNames[it] }, half - choices.first,
            labels.period, if (dates == null) 131f else 67f,
        )
        ClockColumn(ClockField.Period, wheel) { v, i -> v.withHour(v.hour % 12 + (choices.first + i) * 12) }
    }
    if (period != null && labels.periodFirst) add(period)
    val hourNames = hourRows.map { labels.numbers.hour(it, is24Hour) }
    add(ClockColumn(ClockField.Hour, GlassWheelColumn(hourNames, hourRows.indexOf(selected.hour), labels.hour, hourWeight)) { v, i ->
        val hour = if (is24Hour) hourRows[i] else hourRows[i] % 12 + v.hour / 12 * 12
        v.withHour(hour)
    })
    val minuteNames = minuteRows.map { labels.numbers.minutes[it] }
    add(ClockColumn(ClockField.Minute, GlassWheelColumn(minuteNames, minuteRows.indexOf(selected.minute), labels.minute, minuteWeight)) { v, i ->
        v.withMinute(minuteRows[i])
    })
    if (period != null && !labels.periodFirst) add(period)
}

/** Keep touch targets wider than their ink, particularly for one-digit hours. */
@Composable
internal fun ClockWheels(
    value: LocalDateTime, onChange: (LocalDateTime) -> Unit,
    modifier: Modifier, bounds: ClockBounds, showDate: Boolean, locale: Locale,
    is24Hour: Boolean, enabled: Boolean,
) {
    val selected = bounds.select(value)
    val day = bounds.day(selected.toLocalDate())
    val labels = remember(locale) { ClockLabels(locale) }
    val dates = if (showDate) {
        val span = remember(bounds) { bounds.displayDays(day.date) }
        val epoch = day.date.toEpochDay()
        // Allow externally changed dates and very distant explicit bounds without overflowing a lazy-list index.
        val first = minOf(span.start.toEpochDay(), epoch).coerceAtLeast(epoch - 1_000_000_000L)
        val last = maxOf(span.endInclusive.toEpochDay(), epoch).coerceAtMost(epoch + 1_000_000_000L)
        val today = LocalDate.now()
        remember(first, last, labels, today) { DateRows(LocalDate.ofEpochDay(first), LocalDate.ofEpochDay(last), labels, today) }
    } else null
    val columns = remember(selected, day, labels, is24Hour, dates) { clockColumns(selected, day, labels, is24Hour, dates) }
    val pending = remember(selected) { mutableStateOf(selected) }
    if (pending.value != selected) SideEffect { pending.value = selected }
    val style = wheelNumberStyle().copy(color = GlasmioTheme.colors.content)
    val size = remember { TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 23.sp, stepSize = 1.sp) }
    Box(modifier, contentAlignment = Alignment.Center) {
        PickerWheelFrame(
            components = columns.map { it.component },
            onSelect = { column, row ->
                val next = bounds.select(columns[column].apply(pending.value, row))
                pending.value = next
                onChange(next)
            },
            enabled = enabled,
        ) { column, label ->
            val field = columns[column].field
            val first = !showDate && column == 0
            val last = !showDate && column == columns.lastIndex
            val align = when {
                field == ClockField.Date || first -> TextAlign.End
                last -> TextAlign.Start
                else -> TextAlign.Center
            }
            val start = when {
                field == ClockField.Date -> 12.dp
                last -> (if (field == ClockField.Period) 10 else 20).dp
                else -> 0.dp
            }
            val end = when {
                first -> (if (field == ClockField.Period) 10 else 20).dp
                showDate && field == ClockField.Period && !labels.periodFirst -> 7.dp
                else -> 0.dp
            }
            BasicText(
                label, Modifier.fillMaxWidth().padding(start = start, end = end),
                style = style.copy(textAlign = align), maxLines = 1,
                softWrap = false, overflow = TextOverflow.Ellipsis, autoSize = size,
            )
        }
    }
}
