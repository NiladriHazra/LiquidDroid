package dev.runedroid.gallery.components

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.runedroid.compose.GlassDatePickerStyle
import dev.runedroid.compose.LiquidCalendar
import dev.runedroid.compose.LiquidDatePicker
import dev.runedroid.compose.LiquidDateTimePicker
import dev.runedroid.compose.LiquidMonthYearPicker
import dev.runedroid.compose.LiquidSegments
import dev.runedroid.compose.LiquidSelect
import dev.runedroid.compose.LiquidTimePicker
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle

private val dateStyles = listOf(
    GlassDatePickerStyle.Inline to "Inline",
    GlassDatePickerStyle.Wheels to "Wheels",
    GlassDatePickerStyle.Compact to "Compact",
)
private val timeStyles = dateStyles.drop(1)
private enum class Selection { Single, Multiple, Range }
private val selections = Selection.entries.map { it to it.name }

@Composable
private fun <T> PickerOptions(
    label: String, options: List<Pair<T, String>>, selection: T, onSelect: (T) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 44.dp)) {
        val fontScale = LocalDensity.current.fontScale
        if (maxWidth < 80.dp * options.size * fontScale) {
            GlasmioGroupedList {
                CompactPickerRow(label) {
                    LiquidSelect(selection, options.map { it.first }, onSelect, { key ->
                        options.first { it.first == key }.second
                    })
                }
            }
        } else {
            LiquidSegments(
                items = options, selected = selection, onSelected = onSelect,
                modifier = Modifier.fillMaxWidth(), height = 32.dp * fontScale.coerceIn(1f, 1.5f),
            )
        }
    }
}

@Composable
internal fun pickerFormat(skeleton: String): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale, skeleton) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
}

/** Switching presentation keeps one date and time, including when the picker becomes a popover. */
@Composable
internal fun AppointmentPicker(focus: PickerFocus) {
    var value by rememberAppointment()
    var style by rememberSaveable(focus) {
        mutableStateOf(if (focus == PickerFocus.Date) GlassDatePickerStyle.Inline else GlassDatePickerStyle.Wheels)
    }
    PickerOptions("Style", if (focus == PickerFocus.Time) timeStyles else dateStyles, style) { style = it }
    val inline = style == GlassDatePickerStyle.Inline
    val compact = style == GlassDatePickerStyle.Compact
    val control = when {
        compact -> Modifier
        inline -> Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 26.dp)
        else -> Modifier.fillMaxWidth().padding(vertical = 15.dp)
    }
    val picker: @Composable () -> Unit = {
        when (focus) {
            PickerFocus.Date -> LiquidDatePicker(
                value.toLocalDate(), { value = value.with(it) }, control, style,
            )
            PickerFocus.Time -> LiquidTimePicker(
                value.toLocalTime(), { value = value.with(it) }, control, style,
            )
            else -> LiquidDateTimePicker(value, { value = it }, control, style)
        }
    }

    GlasmioGroupedList {
        if (!compact) {
            picker()
        } else if (focus == PickerFocus.DateTime) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val scale = LocalDensity.current.fontScale
                when {
                    maxWidth < 288.dp * scale -> Column { AppointmentFields(value) { value = it } }
                    maxWidth < 352.dp * scale -> GlasmioListRow(
                        "Starts", adjustment = picker, showTopSeparator = false,
                    )
                    else -> CompactPickerRow("Starts", field = picker)
                }
            }
        } else {
            CompactPickerRow(if (focus == PickerFocus.Date) "Date" else "Time", field = picker)
        }
    }

    if (!compact && !inline) {
        val clock = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
        val pattern = when (focus) {
            PickerFocus.Date -> "yMMMMdEEE"
            PickerFocus.Time -> clock
            else -> "yMMMdEEE$clock"
        }
        GlasmioGroupedTableFooter(value.format(pickerFormat(pattern)))
    }
}

@Composable
internal fun MonthYearPicker() {
    var month by rememberSaveable { mutableLongStateOf(YearMonth.now().atDay(1).toEpochDay()) }
    val firstDay = LocalDate.ofEpochDay(month)
    GlasmioGroupedList {
        LiquidMonthYearPicker(
            month = YearMonth.from(firstDay), onMonthChange = { month = it.atDay(1).toEpochDay() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    GlasmioGroupedTableFooter(firstDay.format(pickerFormat("yMMMM")))
}

private val selectedDatesSaver = Saver<Set<LocalDate>, LongArray>(
    save = { dates -> dates.map(LocalDate::toEpochDay).toLongArray() },
    restore = { days -> days.mapTo(mutableSetOf(), LocalDate::ofEpochDay) },
)

@Composable
internal fun CalendarPicker() {
    val feedback = LocalHapticFeedback.current
    var mode by rememberSaveable { mutableStateOf(Selection.Single) }
    var single by rememberSaveable { mutableStateOf<Long?>(null) }
    var monthDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var multiple by rememberSaveable(stateSaver = selectedDatesSaver) {
        mutableStateOf(emptySet<LocalDate>())
    }
    var rangeStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var rangeEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = YearMonth.from(LocalDate.ofEpochDay(monthDay))
    val selected = when (mode) {
        Selection.Single -> setOfNotNull(single?.let(LocalDate::ofEpochDay))
        Selection.Multiple -> multiple
        Selection.Range -> remember(month, rangeStart, rangeEnd) {
            // A range may cross many years. Only this month's cells need a selection set.
            val start = rangeStart
            if (start == null) emptySet() else {
                val end = rangeEnd ?: start
                (1..month.lengthOfMonth()).map(month::atDay).filterTo(mutableSetOf()) { it.toEpochDay() in start..end }
            }
        }
    }

    PickerOptions("Selection", selections, mode) { mode = it }
    GlasmioGroupedList {
        LiquidCalendar(
            date = LocalDate.ofEpochDay(single ?: monthDay),
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, top = 26.dp, end = 22.dp, bottom = 34.dp),
            visibleMonth = month, onVisibleMonthChange = { monthDay = it.atDay(1).toEpochDay() },
            selectedDates = selected,
            decoration = { date ->
                if (mode == Selection.Multiple && date.toEpochDay() == single) {
                    val colors = LocalGlassColors.current
                    val tint = if (date !in multiple) colors.accent else if (colors.isDark) Color.Black else Color.White
                    Box(Modifier.size(4.dp).background(tint, CircleShape))
                }
            },
            onDateChange = { date ->
                val day = date.toEpochDay()
                when (mode) {
                    Selection.Single -> single = day.takeUnless { it == single }
                    Selection.Multiple -> multiple = if (date in multiple) multiple - date else multiple + date
                    Selection.Range -> {
                        val anchor = rangeStart
                        if (anchor == null || rangeEnd != null) {
                            rangeStart = day
                            rangeEnd = null
                        } else {
                            rangeStart = minOf(day, anchor)
                            rangeEnd = maxOf(day, anchor)
                        }
                    }
                }
            },
        )
        if (mode != Selection.Single) {
            GlasmioListRow(
                "Clear selection", titleColor = LocalGlassColors.current.accent, showDisclosure = false,
                enabled = if (mode == Selection.Range) rangeStart != null else multiple.isNotEmpty(),
                onClick = {
                    if (mode == Selection.Range) {
                        rangeStart = null
                        rangeEnd = null
                    } else multiple = emptySet()
                    feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                },
            )
        }
    }
    val format = pickerFormat("yMMMd")
    fun display(day: Long) = LocalDate.ofEpochDay(day).format(format)
    val summary = when (mode) {
        Selection.Single -> return
        Selection.Multiple -> {
            val count = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(multiple.size)
            if (multiple.size == 1) "$count date selected" else "$count dates selected"
        }
        Selection.Range -> {
            val start = rangeStart
            val end = rangeEnd
            when {
                start == null -> "Choose the first date."
                end == null -> "${display(start)} · Choose the other date."
                else -> "${display(start)} – ${display(end)}"
            }
        }
    }
    GlasmioGroupedTableFooter(summary)
}
