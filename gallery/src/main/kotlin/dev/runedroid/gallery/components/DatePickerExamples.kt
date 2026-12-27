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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassDatePickerStyle
import dev.liquiddroid.compose.LiquidCalendar
import dev.liquiddroid.compose.LiquidDatePicker
import dev.liquiddroid.compose.LiquidDateTimePicker
import dev.liquiddroid.compose.LiquidMonthYearPicker
import dev.liquiddroid.compose.LiquidSegments
import dev.liquiddroid.compose.LiquidSelect
import dev.liquiddroid.compose.LiquidTimePicker
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList as GlassGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter as GlassGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow as GlassListRow
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle

private val dateStyles = listOf(
    GlassDatePickerStyle.Inline to "内嵌",
    GlassDatePickerStyle.Wheels to "滚轮",
    GlassDatePickerStyle.Compact to "紧凑",
)
private val timeStyles = dateStyles.drop(1)
private enum class Selection { Single, Multiple, Range }
private val selections = Selection.entries.map {
    it to when (it) { Selection.Single -> "单选"; Selection.Multiple -> "多选"; Selection.Range -> "范围" }
}

@Composable
private fun <T> PickerOptions(
    label: String, options: List<Pair<T, String>>, selection: T, onSelect: (T) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 44.dp)) {
        val fontScale = LocalDensity.current.fontScale
        if (maxWidth < 80.dp * options.size * fontScale) {
            GlassGroupedList {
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
    val locale = LocalLocale.current.platformLocale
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
    PickerOptions("样式", if (focus == PickerFocus.Time) timeStyles else dateStyles, style) { style = it }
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

    GlassGroupedList {
        if (!compact) {
            picker()
        } else if (focus == PickerFocus.DateTime) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val scale = LocalDensity.current.fontScale
                when {
                    maxWidth < 288.dp * scale -> Column { AppointmentFields(value) { value = it } }
                    maxWidth < 352.dp * scale -> GlassListRow(
                        "开始", adjustment = picker, showTopSeparator = false,
                    )
                    else -> CompactPickerRow("开始", field = picker)
                }
            }
        } else {
            CompactPickerRow(if (focus == PickerFocus.Date) "日期" else "时间", field = picker)
        }
    }

    if (!compact && !inline) {
        val clock = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
        val pattern = when (focus) {
            PickerFocus.Date -> "yMMMMdEEE"
            PickerFocus.Time -> clock
            else -> "yMMMdEEE$clock"
        }
        GlassGroupedTableFooter(value.format(pickerFormat(pattern)))
    }
}

@Composable
internal fun MonthYearPicker() {
    var month by rememberSaveable { mutableLongStateOf(YearMonth.now().atDay(1).toEpochDay()) }
    val firstDay = LocalDate.ofEpochDay(month)
    GlassGroupedList {
        LiquidMonthYearPicker(
            month = YearMonth.from(firstDay), onMonthChange = { month = it.atDay(1).toEpochDay() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    GlassGroupedTableFooter(firstDay.format(pickerFormat("yMMMM")))
}

private val selectedDatesSaver = Saver<Set<LocalDate>, LongArray>(
    save = { dates -> dates.map(LocalDate::toEpochDay).toLongArray() },
    restore = { days -> days.mapTo(mutableSetOf(), LocalDate::ofEpochDay) },
)

@Composable
internal fun CalendarPicker() {
    val feedback = LocalHapticFeedback.current
    var mode by rememberSaveable { mutableStateOf(Selection.Single) }
    var single by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var monthDay by rememberSaveable { mutableLongStateOf(single) }
    var multiple by rememberSaveable(stateSaver = selectedDatesSaver) {
        mutableStateOf(emptySet<LocalDate>())
    }
    var rangeStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var rangeEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = YearMonth.from(LocalDate.ofEpochDay(monthDay))
    val selected = when (mode) {
        Selection.Single -> null
        Selection.Multiple -> multiple
        Selection.Range -> remember(month, rangeStart, rangeEnd) {
            // Paint the adjacent pages while swiping without expanding a multi-year
            // range into thousands of dates. Each neighbor has at most 31 days.
            val start = rangeStart
            if (start == null) emptySet() else {
                val from = maxOf(start, month.atDay(1).toEpochDay() - 31L)
                val to = minOf(rangeEnd ?: start, month.atEndOfMonth().toEpochDay() + 31L)
                (from..to).mapTo(mutableSetOf(), LocalDate::ofEpochDay)
            }
        }
    }

    PickerOptions("选择方式", selections, mode) { mode = it }
    GlassGroupedList {
        LiquidCalendar(
            date = LocalDate.ofEpochDay(single),
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, top = 26.dp, end = 22.dp, bottom = 34.dp),
            visibleMonth = month, onVisibleMonthChange = { monthDay = it.atDay(1).toEpochDay() },
            selectedDates = selected,
            decoration = if (mode != Selection.Multiple) null else { date ->
                if (date.toEpochDay() == single) {
                    Box(Modifier.size(4.dp).background(LocalGlassColors.current.accent, CircleShape))
                }
            },
            onDateChange = { date ->
                val day = date.toEpochDay()
                when (mode) {
                    Selection.Single -> single = day
                    Selection.Multiple -> multiple = if (date in multiple) multiple - date else multiple + date
                    Selection.Range -> {
                        val anchor = rangeStart
                        // Closing or restarting a one-day range changes the action
                        // without changing the highlighted set the calendar observes.
                        if (anchor == day && (rangeEnd == null || rangeEnd == day)) {
                            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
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
            GlassListRow(
                "清除选择", titleColor = LocalGlassColors.current.accent, showDisclosure = false,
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
            val locale = LocalLocale.current.platformLocale
            val count = remember(locale, multiple.size) { NumberFormat.getIntegerInstance(locale).format(multiple.size) }
            if (multiple.size == 1) "已选 $count 个日期" else "已选 $count 个日期"
        }
        Selection.Range -> {
            val start = rangeStart
            val end = rangeEnd
            when {
                start == null -> "请选择第一个日期。"
                end == null -> "${display(start)} · 请选择另一个日期。"
                else -> "${display(start)} – ${display(end)}"
            }
        }
    }
    GlassGroupedTableFooter(summary)
}
