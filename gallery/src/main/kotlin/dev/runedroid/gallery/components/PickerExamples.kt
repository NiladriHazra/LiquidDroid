package dev.runedroid.gallery.components

import android.icu.text.DateTimePatternGenerator
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.ui.GlasmioCalendarView
import io.github.neoruaa.glasmio.ui.GlasmioColorPicker
import io.github.neoruaa.glasmio.ui.GlasmioColorWell
import io.github.neoruaa.glasmio.ui.GlasmioDatePicker
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerMode
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerStyle
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioPickerComponent
import io.github.neoruaa.glasmio.ui.GlasmioPickerView
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle

private val calendarModes = listOf(0 to "Single", 1 to "Inline", 2 to "Multiple")
private val selectedDatesSaver = Saver<Set<LocalDate>, LongArray>(
    save = { dates -> dates.map(LocalDate::toEpochDay).toLongArray() },
    restore = { days -> days.mapTo(mutableSetOf(), LocalDate::ofEpochDay) },
)

/** The compact fields and the inline calendar edit the same local appointment. */
@Composable
fun PickerExamples() {
    var day by rememberSaveable { mutableLongStateOf(LocalDate.now().plusDays(1).toEpochDay()) }
    var minutes by rememberSaveable { mutableIntStateOf(17 * 60 + 30) }
    val start = LocalDate.ofEpochDay(day).atTime(minutes / 60, minutes % 60)
    var color by rememberSaveable { mutableIntStateOf(0xFFFF8A24.toInt()) }
    var editingColor by rememberSaveable { mutableStateOf(false) }
    fun chooseDay(value: LocalDate) {
        day = value.toEpochDay()
    }

    Column(Modifier.fillMaxWidth()) {
        GlasmioSectionTitle("Photo session")
        GlasmioGroupedList {
            GlasmioListRow(
                title = "Date",
                showTopSeparator = false,
                trailing = {
                    GlasmioDatePicker(
                        date = start,
                        mode = GlasmioDatePickerMode.Date,
                        style = GlasmioDatePickerStyle.Compact,
                        onDateChange = { chooseDay(it.toLocalDate()) },
                    )
                },
            )
            GlasmioListRow(
                title = "Start time",
                trailing = {
                    GlasmioDatePicker(
                        date = start,
                        mode = GlasmioDatePickerMode.Time,
                        style = GlasmioDatePickerStyle.Compact,
                        minuteInterval = 5,
                        onDateChange = { minutes = it.hour * 60 + it.minute },
                    )
                },
            )
            GlasmioListRow(
                title = "Event color",
                trailing = {
                    GlasmioColorWell(
                        color = Color(color),
                        onClick = { editingColor = true },
                        contentDescription = "Change event color",
                        modifier = Modifier.size(44.dp),
                    )
                },
            )
        }

        SessionDuration(start)

        SessionCalendar(start, Color(color), ::chooseDay)
        SessionCountdown()
    }

    // Keep the sheet in composition until its own exit animation finishes.
    GlasmioColorPicker(
        visible = editingColor,
        selectedColor = Color(color),
        onColorSelected = { color = it.toArgb() },
        onDismiss = { editingColor = false },
        title = "Event color",
    )
}

@Composable
private fun SessionCalendar(start: LocalDateTime, marker: Color, setDay: (LocalDate) -> Unit) {
    val date = start.toLocalDate()
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var month by rememberSaveable(date) { mutableLongStateOf(date.withDayOfMonth(1).toEpochDay()) }
    // Keep multiple selections independent of the primary date and parcel only epoch days.
    var selected by rememberSaveable(stateSaver = selectedDatesSaver) {
        mutableStateOf(emptySet<LocalDate>())
    }
    GlasmioSectionTitle("Calendar", Modifier.padding(top = 14.dp))
    GlasmioSegmentedControl(
        items = calendarModes, selected = mode, onSelected = { mode = it },
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    )
    GlasmioGroupedList {
        val calendar = Modifier.fillMaxWidth().padding(12.dp)
        if (mode == 1) {
            GlasmioDatePicker(
                date = start, onDateChange = { setDay(it.toLocalDate()) }, modifier = calendar,
                mode = GlasmioDatePickerMode.Date, style = GlasmioDatePickerStyle.Inline,
            )
        } else {
            GlasmioCalendarView(
                date = date, modifier = calendar,
                visibleMonth = YearMonth.from(LocalDate.ofEpochDay(month)),
                onVisibleMonthChange = { month = it.atDay(1).toEpochDay() },
                selectedDates = if (mode == 2) selected else null,
                onDateChange = { day ->
                    if (mode == 0) {
                        setDay(day)
                    } else {
                        selected = if (day in selected) selected - day else selected + day
                    }
                },
                decoration = { day ->
                    if (day == date) Box(Modifier.size(5.dp).background(marker, CircleShape))
                },
            )
            if (mode == 2) {
                GlasmioListRow("Selected dates", detail = selected.size.toString())
            }
        }
    }
}

@Composable
private fun SessionCountdown() {
    var shown by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableLongStateOf(15L) }
    GlasmioSectionTitle("Preparation", Modifier.padding(top = 14.dp))
    GlasmioGroupedList {
        GlasmioListRow("Countdown", showTopSeparator = false, trailing = {
            GlasmioSwitch(shown, { shown = it }, Modifier.semantics { contentDescription = "Countdown" })
        })
        if (shown) {
            GlasmioDatePicker(
                countDownDuration = Duration.ofMinutes(minutes),
                onCountDownDurationChange = { minutes = it.toMinutes() },
                minuteInterval = 5, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SessionDuration(start: LocalDateTime) {
    val locale = LocalConfiguration.current.locales[0]
    val clock24 = DateFormat.is24HourFormat(LocalContext.current)
    val units = remember(locale) {
        val short = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
        val names = DateTimePatternGenerator.getInstance(ULocale.forLocale(locale))
        listOf(
            GlasmioPickerComponent(
                labels = (0..8).map { short.format(Measure(it, MeasureUnit.HOUR)) },
                selectedRow = 0,
                contentDescription = names.getAppendItemName(DateTimePatternGenerator.HOUR),
            ),
            GlasmioPickerComponent(
                labels = (0..55 step 5).map { short.format(Measure(it, MeasureUnit.MINUTE)) },
                selectedRow = 0,
                contentDescription = names.getAppendItemName(DateTimePatternGenerator.MINUTE),
            ),
        )
    }
    var hours by rememberSaveable { mutableIntStateOf(1) }
    var fiveMinuteSteps by rememberSaveable { mutableIntStateOf(3) }
    val duration = hours * 60L + fiveMinuteSteps * 5L
    val end = start.plusMinutes(duration)
    val tomorrow = end.toLocalDate() != start.toLocalDate()
    val formatter = remember(locale, clock24, tomorrow) {
        val skeleton = (if (tomorrow) "EEE" else "") + (if (clock24) "Hm" else "hm")
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .withDecimalStyle(DecimalStyle.of(locale))
    }
    GlasmioSectionTitle("Duration", Modifier.padding(top = 14.dp))
    GlasmioGroupedList {
        GlasmioPickerView(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            components = listOf(units[0].copy(selectedRow = hours), units[1].copy(selectedRow = fiveMinuteSteps)),
            onSelectedRowChange = { column, row ->
                if (column == 0) hours = row else fiveMinuteSteps = row
            },
            rowHeight = 38.dp,
            visibleRowCount = 5,
        )
        GlasmioListRow(title = "Ends", detail = if (duration == 0L) "No end time" else end.format(formatter))
    }
}
