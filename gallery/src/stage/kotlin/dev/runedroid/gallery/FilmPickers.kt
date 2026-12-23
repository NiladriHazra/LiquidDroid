package dev.runedroid.gallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.compose.GlassDatePickerStyle
import dev.liquiddroid.compose.GlassWheelColumn
import dev.liquiddroid.compose.LiquidCalendar
import dev.liquiddroid.compose.LiquidButton
import dev.liquiddroid.compose.LiquidColorPicker
import dev.liquiddroid.compose.LiquidColorWell
import dev.liquiddroid.compose.LiquidCountdownPicker
import dev.liquiddroid.compose.LiquidDatePicker
import dev.liquiddroid.compose.LiquidDateTimePicker
import dev.liquiddroid.compose.LiquidMonthYearPicker
import dev.liquiddroid.compose.LiquidPane
import dev.liquiddroid.compose.LiquidTimePicker
import dev.liquiddroid.compose.LiquidTimerPicker
import dev.liquiddroid.compose.LiquidWheelPicker
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

private val accentSaver = Saver<Color, Long>(save = { it.value.toLong() }, restore = { Color(it.toULong()) })
private val filmDay = LocalDate.of(2027, 6, 16)
private val filmTime = LocalTime.of(9, 30)
private val destinations = listOf(
    "Amsterdam", "Berlin", "Copenhagen", "Florence", "Kyoto", "Lisbon",
    "Milan", "Oslo", "Paris", "Prague", "Rome", "Seoul", "Tokyo", "Vienna",
)

// Keep the dates, language and wheel order repeatable across takes. Every selection
// belongs to the control being filmed and changes through its normal input path.
@Composable
internal fun FilmPickers(id: String) {
    key(id) {
        when (id) {
            "color-well" -> {
                var accent by rememberSaveable(stateSaver = accentSaver) { mutableStateOf(Color(0xFF5E30EB)) }
                LiquidPane(Modifier.width(288.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 24.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Accent color", Modifier.weight(1f), color = Color(0xFF18181B),
                            fontSize = 19.sp, fontWeight = FontWeight.Medium,
                        )
                        LiquidColorWell(accent, { accent = it }, "Colors", Modifier.size(50.dp))
                    }
                }
            }
            "color" -> {
                var color by rememberSaveable(stateSaver = accentSaver) { mutableStateOf(Color(0xFFFE6250)) }
                var visible by rememberSaveable { mutableStateOf(true) }
                if (!visible) {
                    LiquidButton("Open colors", { visible = true })
                }
                LiquidColorPicker(visible, color, { color = it }, { visible = false }, "Colors")
            }
            else -> LiquidPane(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                    FilmWheelOrCalendar(id)
                }
            }
        }
    }
}

@Composable
private fun FilmWheelOrCalendar(id: String) {
    val width = Modifier.fillMaxWidth()
    val wheels = GlassDatePickerStyle.Wheels
    when (id) {
        "calendar", "date" -> {
            var day by rememberSaveable { mutableStateOf(filmDay) }
            if (id == "calendar") {
                LiquidCalendar(day, { day = it }, width, locale = Locale.US)
            } else {
                LiquidDatePicker(day, { day = it }, width, wheels, locale = Locale.US)
            }
        }
        "month-year" -> {
            var month by rememberSaveable { mutableStateOf(YearMonth.from(filmDay)) }
            LiquidMonthYearPicker(month, { month = it }, width, locale = Locale.US)
        }
        "time" -> {
            var time by rememberSaveable { mutableStateOf(filmTime) }
            LiquidTimePicker(
                time, { time = it }, width, wheels, minuteInterval = 5, locale = Locale.US, is24Hour = false,
            )
        }
        "date-time" -> {
            var start by rememberSaveable { mutableStateOf(filmDay.atTime(filmTime)) }
            LiquidDateTimePicker(
                start, { start = it }, width, wheels, minuteInterval = 5, locale = Locale.US, is24Hour = false,
            )
        }
        "timer" -> {
            var duration by rememberSaveable { mutableStateOf(Duration.ofMinutes(75).plusSeconds(30)) }
            LiquidTimerPicker(duration, { duration = it }, width)
        }
        "countdown" -> {
            var duration by rememberSaveable { mutableStateOf(Duration.ofMinutes(90)) }
            LiquidCountdownPicker(duration, { duration = it }, width, minuteInterval = 5, locale = Locale.US)
        }
        "wheel" -> {
            var selected by rememberSaveable { mutableIntStateOf(4) }
            LiquidWheelPicker(
                components = listOf(GlassWheelColumn(destinations, selected, "Destination")),
                onSelectedRowChange = { _, row -> selected = row },
                modifier = width, rowHeight = 32.dp, visibleRowCount = 7,
            )
        }
        else -> error("Unknown picker scene $id")
    }
}
